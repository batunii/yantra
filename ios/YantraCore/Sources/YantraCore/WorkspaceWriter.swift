import Foundation

/// Every write the app makes, expressed as a change to a file — the port of `WorkspaceWriter.kt`.
/// The file changes first; the index only ever learns what the files already say.
public final class WorkspaceWriter {
    public enum Change { case structural, edit, ink }
    public struct ReadOnly: Error { public let formatVersion: Int }

    public let store: WorkspaceStore
    public let device: String?
    public var onChange: (Change) -> Void = { _ in }
    /// The login signed in for a shared workspace: who a new task is by (`by:<login>`), and who is
    /// on one that is started (`on:<login>`). Nil for Personal, where it could only ever say you,
    /// and before sign-in, when there is nobody to name.
    public var author: () -> String? = { nil }
    /// Cross-process, and the one sync takes before swapping a file in: see `WorkspaceLock`.
    private let lock: WorkspaceLock

    public init(store: WorkspaceStore, device: String?) { self.store = store; self.device = device; lock = WorkspaceLock(root: store.root) }

    /// `author()`, with nobody signed in and an empty name both nil.
    private func signedIn() -> String? { author().flatMap { $0.isEmpty ? nil : $0 } }

    func guardWritable() throws {
        if store.isReadOnly { throw ReadOnly(formatVersion: store.readManifest()?.formatVersion ?? -1) }
    }

    private func newId() -> String { UUID().uuidString.lowercased() }

    /// Rewrites a page through `transform`, stamping `modified_at` only when something changed.
    @discardableResult
    public func editPage(_ pageId: String, change: Change = .edit, _ transform: (PageDoc) -> PageDoc) throws -> Bool {
        try guardWritable()
        lock.lock(); defer { lock.unlock() }
        guard let page = store.ownPage(pageId) else {
            if store.readPage(pageId) != nil { throw Misfiled() }
            return false
        }
        let next = transform(page)
        if next == page { return false }
        try save(next)
        onChange(change)
        return true
    }

    /// Writes a page that has changed. The caller holds the lock.
    private func save(_ page: PageDoc) throws { try store.savePage(stamped(page)) }

    /// A page as it is written: when, and by which phone.
    func stamped(_ page: PageDoc) -> PageDoc {
        var stamped = store.tidied(page)
        stamped.modifiedAt = Date()
        stamped.device = device
        return stamped
    }

    public func createTopLevel(type: String, title: String?, systemKey: String? = nil) throws -> String {
        try guardWritable()
        let id = newId()
        let page = PageDoc(id: id, type: type, parent: nil, title: title, systemKey: systemKey, modifiedAt: Date(), device: device, blocks: [])
        try locked { try store.savePage(page) }
        onChange(.structural)
        return id
    }

    /// Makes sure a task — or an event — has a page of its own, because it is about to hold
    /// something. `WorkspaceWriter.ensurePage`.
    ///
    /// The page takes its type from the line that names it (`type: task` or `type: event`), its
    /// parent from the page that line is on, and no title: a parented page is named by its line.
    /// This used to write `type: task` whatever the line was, so the first note added under an event
    /// made a page that called the event a task.
    private func ensurePage(_ id: String, parent: String, type: String) throws {
        if store.ownPage(id) == nil {
            // A file that is there is never started again: it says it is another page, or cannot be read.
            if try store.contents(of: store.pageFile(id)) != nil { throw Misfiled() }
            try store.savePage(PageDoc(id: id, type: type, parent: parent, title: nil, modifiedAt: Date(), device: device, blocks: []))
        }
    }

    /// Which page holds the task or event line with this id, and what kind of line it is.
    public func locateLine(_ id: String) -> (page: String, type: String)? {
        for p in store.ownPages() {
            for b in p.blocks {
                if case let .task(t) = b, t.id == id { return (p.id, NodeType.task) }
                if case let .event(e) = b, e.id == id { return (p.id, NodeType.event) }
            }
        }
        return nil
    }

    /// Adds a block to a page, after `afterIndex` or at the end. Mints an id for tasks and ink.
    public func addBlock(to pageId: String, type: String, text: String, afterIndex: Int? = nil, indent: Int = 0,
                         due: DueSpec? = nil, priority: String? = nil, labels: [String] = [],
                         deadline: LocalDate? = nil, assignee: String? = nil) throws -> String {
        try guardWritable()
        let text = OneLine.spaces(text)
        var id = ""
        let block: Block
        switch type {
        case NodeType.task:
            id = newId()
            block = .task(TaskRef(id: id, title: text, indent: indent, due: due, deadline: deadline, priority: priority,
                                  labels: labels, assignee: assignee, author: signedIn()))
        case NodeType.ink: id = newId(); block = .ink(id: id, indent: indent)
        // The text carries the file name, which is what the line points at: the bytes are written
        // beside the page, and the block only names them.
        // The line holds the picture's id alone, as Android's does; a file name is cut back to it.
        case NodeType.image: block = .image(uri: text.hasSuffix(".jpg") ? String(text.dropLast(4)) : text, indent: indent)
        case NodeType.heading: block = .heading(text, indent: indent)
        case NodeType.bullet: block = .bullet(text, indent: indent)
        case NodeType.numbered: block = .numbered(text, indent: indent)
        default: block = .prose(text, indent: indent)
        }
        // A task's page is created lazily when it first holds a block. If the target is a task (or
        // an event) with no page yet, make one under its home page.
        if store.ownPage(pageId) == nil {
            guard let (home, kind) = locateLine(pageId) else { throw ReadOnly(formatVersion: -2) }
            try ensurePage(pageId, parent: home, type: kind)
        }
        var index = -1
        let added = try editPage(pageId, change: .structural) { page in
            var p = page
            let at = afterIndex.map { min($0 + 1, p.blocks.count) } ?? p.blocks.count
            p.blocks.insert(block, at: at)
            index = at
            return p
        }
        // It can go between the two: a repository adopted, or a sync.
        if !added { throw NotHere(what: "page", id: pageId) }
        if id.isEmpty { id = WorkspaceIndex.blockId(pageId: pageId, index: index) }
        return id
    }

    /// Puts a pasted picture where the caret is, and returns the line the caret goes on to
    /// (`NodePageViewModel.pasteImage`). Nil when there is no such line; nothing is written then.
    ///
    /// On a bullet or numbered line it becomes an item of that list, beside the marker and at the
    /// line's depth; on any other line it is a picture line. Either way it takes the line's place when
    /// that was empty, so pasting on a fresh "1." puts the picture *at* 1., and a new line of the
    /// same kind follows it. One write, so the numbering never shows a half-made list.
    public func pastePicture(_ id: String, on pageId: String, at index: Int) throws -> Int? {
        var next: Int?
        try editPage(pageId, change: .structural) { page in
            guard page.blocks.indices.contains(index) else { return page }
            var p = page
            let line = p.blocks[index], depth = line.indent
            let pair: [Block]
            switch line {
            case .bullet: pair = [.bullet(ImageEmbed.of(id), indent: depth), .bullet("", indent: depth)]
            case .numbered: pair = [.numbered(ImageEmbed.of(id), indent: depth), .numbered("", indent: depth)]
            default: pair = [.image(uri: id, indent: depth), .prose("", indent: depth)]
            }
            let replaceable = [NodeType.paragraph, NodeType.bullet, NodeType.numbered].contains(line.nodeType)
                && KText.isBlank(line.text ?? "")
            let at = replaceable ? index : index + 1
            if replaceable { p.blocks.remove(at: index) }
            p.blocks.insert(contentsOf: pair, at: at)
            next = at + 1
            return p
        }
        return next
    }

    // MARK: events

    /// Adds an event line to a page. Mints an id, the way a task line gets one. It goes under the line
    /// whose id is `afterId` when that is on the page, and at the end otherwise.
    @discardableResult
    public func addEvent(to pageId: String, title: String, time: EventTime, afterIndex: Int? = nil, afterId: String? = nil, indent: Int = 0,
                         forTaskId: String? = nil, location: String? = nil, color: String? = nil,
                         external: ExternalRef? = nil, reminderMin: Int? = nil, rrule: String? = nil,
                         labels: [String] = [], attendees: [String] = [], priority: String? = nil) throws -> String {
        try guardWritable()
        let id = newId()
        let block = Block.event(EventRef(id: id, title: OneLine.spaces(title), time: time, rrule: rrule, forTaskId: forTaskId,
                                         external: external, color: color, location: location,
                                         reminderMin: reminderMin, labels: labels, attendees: attendees,
                                         priority: priority, indent: indent))
        if store.ownPage(pageId) == nil {
            guard let (home, kind) = locateLine(pageId) else { throw ReadOnly(formatVersion: -2) }
            try ensurePage(pageId, parent: home, type: kind)
        }
        let added = try editPage(pageId, change: .structural) { page in
            var p = page
            let after = afterId.flatMap { id in
                p.blocks.firstIndex { b in
                    switch b { case let .task(t): return t.id == id; case let .event(e): return e.id == id; default: return false }
                }
            } ?? afterIndex
            p.blocks.insert(block, at: after.map { min($0 + 1, p.blocks.count) } ?? p.blocks.count)
            return p
        }
        if !added { throw NotHere(what: "page", id: pageId) }
        return id
    }

    /// Which page holds an event's line, and the line's index.
    public func locate(eventId: String) -> (String, Int)? {
        for p in store.ownPages() {
            if let i = p.blocks.firstIndex(where: { if case let .event(e) = $0 { return e.id == eventId }; return false }) { return (p.id, i) }
        }
        return nil
    }

    public func editEvent(_ eventId: String, _ transform: (EventRef) -> EventRef) throws {
        guard let (home, _) = locate(eventId: eventId) else { throw NotHere(what: "event", id: eventId) }
        try editPage(home) { page in
            var p = page
            p.blocks = p.blocks.map { b in
                if case let .event(e) = b, e.id == eventId { return .event(transform(e)) }
                return b
            }
            return p
        }
    }

    public func setEventTime(_ eventId: String, _ time: EventTime) throws {
        try editEvent(eventId) { var x = $0; x.time = time; return x }
    }

    /// A block on the calendar now runs from `start` to `end` — `CalendarViewModel.spanTo`.
    ///
    /// One write for a move and for a pull at either end, because they are one fact about a block said
    /// three ways. A task carries it as when it is due and how long it is blocked out for, so dragging
    /// a due task says the same thing about it that dragging an event says about an event. Everything
    /// else on the line stays as it is.
    public func setSpan(_ nodeId: String, from start: LocalDateTime, to end: LocalDateTime, zone: TimeZone = .current) throws {
        guard let home = locate(eventId: nodeId)?.0 ?? locate(taskId: nodeId)?.0 else { throw NotHere(what: "block", id: nodeId) }
        try editPage(home, change: .structural) { page in
            var p = page
            // By its id, found again inside the edit: the page may have changed since.
            p.blocks = p.blocks.map { b in
                switch b {
                case let .event(e) where e.id == nodeId:
                    var x = e
                    x.time.start = start
                    x.time.end = max(end, start)
                    return .event(x)
                case let .task(t) where t.id == nodeId:
                    guard var due = t.due else { return b }
                    var x = t
                    let minutes = start.seconds(until: end) / 60
                    due.value = .at(start.instant(in: zone))
                    if minutes > 0 { due.duration = .minutes(minutes) }
                    x.due = due
                    return .task(x)
                default: return b
                }
            }
            return p
        }
    }

    /// Time set aside for a task, one line right under the task's own — `CalendarViewModel.createSitting`.
    ///
    /// No title: it is drawn with the task's. Its reminder is at the time and not before it, since a
    /// sitting is not an appointment you have to travel to.
    @discardableResult
    public func addSitting(for taskId: String, on pageId: String, from start: LocalDateTime, to end: LocalDateTime) throws -> String {
        try addEvent(to: pageId, title: "", time: EventTime(start: start, end: end), afterId: taskId, forTaskId: taskId, reminderMin: 0)
    }

    public func setEventTitle(_ eventId: String, _ title: String) throws {
        try editEvent(eventId) { var x = $0; x.title = OneLine.spaces(title); return x }
    }

    /// Removes an event line, and then the page its notes are on. A sitting is only ever time set aside,
    /// so deleting it leaves the task it was for exactly where it was.
    public func deleteEvent(_ eventId: String) throws {
        guard let (home, _) = locate(eventId: eventId) else { throw NotHere(what: "event", id: eventId) }
        var gone: Block?
        try editPage(home, change: .structural) { page in
            var p = page
            // Found again inside the edit: the page may have changed since.
            guard let i = p.blocks.firstIndex(where: { if case let .event(e) = $0 { return e.id == eventId }; return false }) else { return p }
            gone = p.blocks.remove(at: i)
            return p
        }
        if let gone { locked { _ = store.dropFiles(of: [gone]) } }
    }

    /// Cancels one occurrence of a repeat by writing the tombstone line the series reads, rather
    /// than rewriting the series line itself — which is what two devices cancelling two different
    /// days would otherwise collide on.
    @discardableResult
    public func cancelOccurrence(of seriesEventId: String, at start: LocalDateTime) throws -> String? {
        guard let (home, _) = locate(eventId: seriesEventId),
              let page = store.readPage(home),
              case let .event(series)? = page.blocks.first(where: { if case let .event(e) = $0 { return e.id == seriesEventId }; return false })
        else { return nil }
        let span = ISODuration(seconds: series.time.start.seconds(until: series.time.end))
        let time = EventTime(start: start, end: start.adding(seconds: span.seconds), zone: series.time.zone, allDay: series.time.allDay)
        try guardWritable()
        let id = newId()
        try editPage(home, change: .structural) { p in
            var page = p
            page.blocks.append(.event(EventRef(id: id, title: series.title, time: time,
                                               series: SeriesRef(series.id, originalStart: start), cancelled: true)))
            return page
        }
        return id
    }

    // MARK: other line fields

    public func setDeadline(_ taskId: String, _ deadline: LocalDate?) throws {
        try editTask(taskId) { var x = $0; x.deadline = deadline; return x }
    }

    public func setAssignee(_ taskId: String, _ assignee: String?) throws {
        try editTask(taskId) { var x = $0; x.assignee = assignee; return x }
    }

    public func setLabels(_ taskId: String, _ labels: [String]) throws {
        try editTask(taskId) { var x = $0; x.labels = labels; return x }
    }

    /// Links a task to a meeting in somebody else's calendar, or unlinks it.
    public func setExternal(_ taskId: String, _ external: ExternalRef?) throws {
        try editTask(taskId) { var x = $0; x.external = external; return x }
    }

    /// The colour a list wears, by palette name. On the page, because it is a choice somebody made.
    public func setPageColor(_ pageId: String, _ color: String?) throws {
        try editPage(pageId) { var p = $0; p.color = color; return p }
    }

    /// Pins a list to the top of Home, or takes it off — `NodeRepository.setPinned`. Always written
    /// as a value once somebody has chosen, so "said no" is never mistaken for "never said".
    public func setPinned(_ pageId: String, _ pinned: Bool) throws {
        try editPage(pageId) { var p = $0; p.pinned = pinned; return p }
    }

    /// The emoji a list wears instead of its mark. Cleaned to one user-perceived character on the
    /// way in, so what reaches the file is what the slot can actually hold.
    public func setPageIcon(_ pageId: String, _ icon: String?) throws {
        let cleaned = ListIcon.clean(icon)
        try editPage(pageId) { var p = $0; p.icon = cleaned; return p }
    }

    /// Which page holds a task's line, and the line's index.
    ///
    /// A task line written by hand has no `^id`, and the index knows it by its place instead
    /// (`WorkspaceIndex.blockId`, `<page>~<line>`). That name is found here too, as long as the line
    /// there is still a task with no id: its checkbox was drawn and did nothing when tapped.
    public func locate(taskId: String) -> (String, Int)? { locate(taskId: taskId, notOn: nil) }

    /// `notOn`, for a move that stopped half way: the line is on the page it goes to as well.
    private func locate(taskId: String, notOn: String?) -> (String, Int)? {
        guard !taskId.isEmpty else { return nil }
        for p in store.ownPages() where p.id != notOn {
            if let i = p.blocks.firstIndex(where: { if case let .task(t) = $0 { return t.id == taskId }; return false }) { return (p.id, i) }
        }
        if let cut = taskId.lastIndex(of: "~"), let i = Int(taskId[taskId.index(after: cut)...]) {
            let pageId = String(taskId[..<cut])
            if pageId != notOn, let blocks = store.ownPage(pageId)?.blocks, blocks.indices.contains(i),
               case let .task(t) = blocks[i], t.id.isEmpty { return (pageId, i) }
        }
        return nil
    }

    public func editTask(_ taskId: String, _ transform: (TaskRef) -> TaskRef) throws {
        guard let (home, at) = locate(taskId: taskId) else { throw NotHere(what: "task", id: taskId) }
        try editPage(home) { page in
            var p = page
            p.blocks = p.blocks.enumerated().map { i, b in
                // An id-less line only by its place, and only while it is still id-less there.
                if case let .task(t) = b, t.id == taskId || (t.id.isEmpty && i == at) { return .task(transform(t)) }
                return b
            }
            return p
        }
    }

    public func setDone(_ taskId: String, _ done: Bool) throws {
        try editTask(taskId) { t in
            var x = t
            x.status = done ? .done : .open
            x.doneAt = done ? .today() : nil
            // Finished is finished for everybody on it.
            x.startedBy = []
            return x
        }
        onChange(.structural)
    }

    /// The middle state: picked up, not finished — `NodeRepository.setInProgress`.
    ///
    /// Starting adds you to the line's `on:`; putting it down takes only you off, and the task stays
    /// in progress while somebody else is still on it. With nobody signed in, and in Personal, it is
    /// one flag for whoever is looking.
    public func setInProgress(_ taskId: String, _ on: Bool) throws {
        let me = signedIn()
        func isMe(_ who: String) -> Bool { who.caseInsensitiveCompare(me ?? "") == .orderedSame }
        try editTask(taskId) { t in
            if t.status == .done { return t }
            var x = t
            let already = t.status == .inProgress ? t.startedBy : []
            if on {
                x.status = .inProgress
                x.startedBy = already
                if let me, !already.contains(where: isMe) { x.startedBy.append(me) }
            } else {
                x.startedBy = me == nil ? [] : already.filter { !isMe($0) }
                x.status = x.startedBy.isEmpty ? .open : .inProgress
            }
            return x
        }
    }

    public func setTitle(_ taskId: String, _ title: String) throws {
        try editTask(taskId) { t in var x = t; x.title = OneLine.spaces(title); return x }
    }

    public func setDue(_ taskId: String, _ due: DueSpec?) throws {
        try editTask(taskId) { t in var x = t; x.due = due; return x }
    }

    public func setPriority(_ taskId: String, _ priority: String?) throws {
        try editTask(taskId) { t in var x = t; x.priority = priority; return x }
    }

    /// Changes the kind of the line at `index`, keeping its text and depth —
    /// `WorkspaceWriter.convertBlock`, with the two cases `NodePageScreen`'s chips settle first.
    /// `text` is what is in the field and not yet saved, if anything. Returns the id the line ends
    /// up with, or nil when there is no such line.
    ///
    /// - The same kind: only the text is saved. A task keeps its `^id`, which is what its page is
    ///   found by, and everything else on its line.
    /// - An event: it has a time no line of text can hold, so the new kind goes in below it.
    /// - A task with something on its page stays a task, or the page would be left with no line
    ///   naming it. An empty page is deleted, and the time set aside for the task goes with it, as
    ///   when a task is deleted. Both only once the line has changed.
    /// - A drawing or a picture is not a line of text and is left alone.
    ///
    /// A line that becomes a task is given an id here, and `by:` in a shared workspace.
    @discardableResult
    public func convertBlock(pageId: String, index: Int, to type: String, text: String? = nil) throws -> String? {
        try guardWritable()
        guard let page = store.readPage(pageId), page.blocks.indices.contains(index), NodeType.textual.contains(type) else { return nil }
        let block = page.blocks[index]
        let here = WorkspaceIndex.blockId(pageId: pageId, index: index)
        let ownId: String
        switch block {
        case let .task(t) where !t.id.isEmpty: ownId = t.id
        case let .event(e) where !e.id.isEmpty: ownId = e.id
        default: ownId = here
        }
        if block.nodeType == NodeType.event {
            if let text, text != block.text { try editBlockText(pageId: pageId, line: LineRef(block, at: index), text: text) }
            return try addBlock(to: pageId, type: type, text: "", afterIndex: index, indent: block.indent)
        }
        guard NodeType.textual.contains(block.nodeType) else { return ownId }
        if block.nodeType == type {
            if let text, text != block.text { try editBlockText(pageId: pageId, line: LineRef(block, at: index), text: text) }
            return ownId
        }
        var wasTask: String?
        if case let .task(t) = block, !t.id.isEmpty {
            if store.readPage(t.id)?.blocks.isEmpty == false {
                if let text, text != t.title { try editBlockText(pageId: pageId, line: LineRef(block, at: index), text: text) }
                return t.id
            }
            wasTask = t.id
        }
        let words = text ?? block.text ?? ""
        let id = type == NodeType.task ? newId() : here
        var applied = false
        try editPage(pageId, change: .structural) { page in
            var p = page
            // Still the line that was read above: a sync may have written between.
            guard p.blocks.indices.contains(index), p.blocks[index] == block else { return p }
            // Nothing has been written on its page meanwhile either.
            if let wasTask, store.readPage(wasTask)?.blocks.isEmpty == false { return p }
            applied = true
            let indent = p.blocks[index].indent
            switch type {
            case NodeType.task: p.blocks[index] = .task(TaskRef(id: id, title: words, indent: indent, author: signedIn()))
            case NodeType.heading: p.blocks[index] = .heading(words, indent: indent)
            case NodeType.bullet: p.blocks[index] = .bullet(words, indent: indent)
            case NodeType.numbered: p.blocks[index] = .numbered(words, indent: indent)
            default: p.blocks[index] = .prose(words, indent: indent)
            }
            return p
        }
        if applied, let wasTask {
            if store.readPage(wasTask)?.blocks.isEmpty != false { try dropOwned(by: [block]) }
        }
        return applied ? id : nil
    }

    // MARK: a line held open while the page may move under it

    /// `convertBlock` for a line that was opened a while ago, found again wherever it now is. Returns
    /// the line as it is afterwards, or nil, with nothing written, when it is no longer on the page.
    public func convertBlock(pageId: String, line: LineRef, to type: String, text: String? = nil) throws -> LineRef? {
        guard let page = store.readPage(pageId), let i = line.find(in: page.blocks) else { return nil }
        // Nothing typed: the words the line has now are kept.
        let words = text == line.text ? nil : text
        guard try convertBlock(pageId: pageId, index: i, to: type, text: words) != nil,
              let now = store.readPage(pageId)?.blocks, now.indices.contains(i) else { return nil }
        return LineRef(now[i], at: i)
    }

    /// Saves what was typed on `line`, found again inside the edit, so the words never land on
    /// whatever has taken its place. False when the line is no longer on the page.
    ///
    /// Words left as they were write nothing, so a title changed elsewhere meanwhile stays.
    @discardableResult
    public func editBlockText(pageId: String, line: LineRef, text: String) throws -> Bool {
        try saveWords(pageId: pageId, line: line, text: text) != nil
    }

    /// Where the line was found, or nil. `reading` is what the words say (`WorkspaceIndex.reading`),
    /// put on the task in the same write.
    func saveWords(pageId: String, line: LineRef, text: String, reading: Captured? = nil, known: WorkspaceIndex? = nil) throws -> Int? {
        let text = OneLine.spaces(text)
        // Nothing to write, so nothing to refuse: a line on a read-only page could not be let go of.
        if reading == nil, text == line.text { return store.readPage(pageId).flatMap { line.find(in: $0.blocks) } }
        var at: Int?
        try editPage(pageId) { page in
            var p = page
            at = line.find(in: p.blocks)
            guard let i = at else { return p }
            if let reading, case let .task(t) = p.blocks[i] {
                // Left as it was here and changed elsewhere: what it said is not there any more.
                if text != line.text || t.title == line.text { p.blocks[i] = .task(reading.put(on: t, known: known ?? WorkspaceIndex())) }
            } else if text != line.text {
                p.blocks[i] = p.blocks[i].withText(text)
            }
            return p
        }
        return at
    }

    /// What closing a line came to, and where its words are on the page now.
    public enum Closed: Equatable, Sendable {
        case saved(at: Int)
        /// The line has been changed or taken away: what was typed is a note here instead.
        case kept(at: Int)
        /// The same, with nothing typed to keep.
        case gone

        public var at: Int? {
            switch self {
            case let .saved(at), let .kept(at): return at
            case .gone: return nil
            }
        }
    }

    /// Closes an open line. When it has been changed or taken away meanwhile, what was typed is kept
    /// as a note where it was: neither written over another line nor lost.
    ///
    /// So closing one can put a line on the page, and the line closed may have moved. Anything then
    /// put beside it goes by the place returned here, never by the one it was opened at.
    ///
    /// A new task's line is saved as `reading` has it, and its tags are registered beside those `known`
    /// has. Kept as a note it is all its words. When this throws the line is still open, and closing
    /// it again does the whole of it again.
    public func closeLine(pageId: String, line: LineRef, text: String, reading: Captured? = nil,
                          known: WorkspaceIndex? = nil) throws -> Closed {
        let text = OneLine.spaces(text)
        if let at = try saveWords(pageId: pageId, line: line, text: text, reading: reading, known: known) {
            let tags: [String] = (known ?? WorkspaceIndex()).attaching(reading?.labels ?? [], to: [])
            for tag in tags { try upsertLabel(tag, known: known) }
            return .saved(at: at)
        }
        // A page that has gone is not made again for it.
        guard text != line.text, !KText.isBlank(text) else { return .gone }
        // Where it was, or at the end of a page that is shorter now.
        var at = 0
        let added = try editPage(pageId, change: .structural) { page in
            var p = page
            at = min(line.index, p.blocks.count)
            p.blocks.insert(.prose(text, indent: 0), at: at)
            return p
        }
        return added ? .kept(at: at) : .gone
    }

    /// `closeLine`, for a caller that only asks whether the line was there.
    public func commitLine(pageId: String, line: LineRef, text: String) throws -> Bool {
        if case .saved = try closeLine(pageId: pageId, line: line, text: text) { return true }
        return false
    }

    /// `indentBlock` on the line that was opened. False when it is no longer there.
    @discardableResult
    public func indentBlock(pageId: String, line: LineRef, by delta: Int) throws -> Bool {
        guard let i = store.readPage(pageId).flatMap({ line.find(in: $0.blocks) }) else { return false }
        try indentBlock(pageId: pageId, index: i, by: delta)
        return true
    }

    /// `removeBlock` on the line that was opened. False, with nothing removed, when it is no longer there.
    @discardableResult
    public func removeBlock(pageId: String, line: LineRef) throws -> Bool {
        guard let blocks = store.readPage(pageId)?.blocks, let i = line.find(in: blocks) else { return false }
        return try removeBlock(pageId: pageId, index: i, expecting: blocks[i])
    }

    /// Edits a non-task block's text by its line on a page.
    public func editBlockText(pageId: String, index: Int, text: String) throws {
        let text = OneLine.spaces(text)
        try editPage(pageId) { page in
            var p = page
            guard index < p.blocks.count else { return p }
            p.blocks[index] = p.blocks[index].withText(text)
            return p
        }
    }

    /// Nudges a block's visual indent, clamped so it cannot go negative or run away.
    ///
    /// Indent is *visual*, not nesting — a guillemet on the front of the line, which markdown reads
    /// as nothing. Four levels is as deep as a phone can show a line and still leave room for it.
    public func indentBlock(pageId: String, index: Int, by delta: Int) throws {
        try editPage(pageId) { page in
            var p = page
            guard index < p.blocks.count else { return p }
            let next = min(max(p.blocks[index].indent + delta, 0), 4)
            p.blocks[index] = p.blocks[index].withIndent(next)
            return p
        }
    }

    public func removeBlock(pageId: String, index: Int) throws {
        try removeBlock(pageId: pageId, index: index, expecting: nil)
    }

    @discardableResult
    private func removeBlock(pageId: String, index: Int, expecting: Block?) throws -> Bool {
        var removed: Block?
        try editPage(pageId, change: .structural) { page in
            var p = page
            guard index < p.blocks.count, expecting.map({ $0 == p.blocks[index] }) ?? true else { return p }
            removed = p.blocks.remove(at: index)
            return p
        }
        guard let line = removed else { return false }
        // The files after the write, which throws when the line is still there.
        try dropOwned(by: [line])
        return true
    }

    /// Removes the time set aside for a task that no longer exists.
    ///
    /// A **sitting** is an event line whose whole meaning is `for:<task>` — it carries no title of
    /// its own and draws with the task's words, because storing the name twice would give two places
    /// to rename from. So when the task goes, the sitting is not merely stale: it cannot even say
    /// what it is. It stayed on the calendar as a block with no words in it, which is exactly what
    /// "I deleted the task and it is still on my calendar" looks like.
    ///
    /// Every page, not just the task's own: a sitting lives beside the task's line, and a task that
    /// has been moved leaves its sittings on the page it came from.
    func dropSittings(for taskId: String) throws {
        if try locked({ try dropSittings(of: [taskId]) }) { onChange(.structural) }
    }

    /// The files of lines that have gone, and the time set aside for the tasks among them.
    private func dropOwned(by lines: [Block]) throws {
        if try locked({ try dropSittings(of: store.dropFiles(of: lines)) }) { onChange(.structural) }
    }

    public func deletePage(_ id: String) throws {
        try guardWritable()
        try locked {
            // A list in a group has a line on the group's page. Left on any of them it reads as a task.
            if let page = store.ownPage(id), !WorkspaceStore.canBelongToALine(page) { try unfile(id, keeping: nil) }
            store.deletePage(id)
        }
        // The other half of the same rule as `removeBlock`: whatever time was set aside for this
        // goes with it, or the calendar keeps drawing a block for something that is not there.
        try dropSittings(for: id)
        onChange(.structural)
    }

    /// Moves the line at `from`, and everything indented under it, to where a single line moved to
    /// `to` would land (`BlockRuns.move`), then brings the indents back to a legal depth.
    ///
    /// `shown`, when `to` was counted among only some of the page's lines. Answered here, against
    /// the file, and not by the caller against what its screen was drawn from.
    public func moveBlock(pageId: String, from: Int, to: Int, shown: ((Block) -> Bool)? = nil) throws {
        try editPage(pageId, change: .structural) { page in
            var p = page
            guard p.blocks.indices.contains(from) else { return p }
            let slot = shown.map { BlockRuns.slotAmong(p.blocks, from: from, to: to, shown: $0) } ?? to
            p.blocks = BlockRuns.normalized(BlockRuns.move(p.blocks, from: from, to: slot))
            return p
        }
    }

    /// The commit half of a drag: `to` is counted in the rows the page shows, which on a list page
    /// is its tasks and events only (`NodeRepository.moveToIndex`).
    public func moveRow(pageId: String, from: Int, to: Int) throws {
        guard let type = store.readPage(pageId)?.type else { return }
        let document = type == NodeType.task || type == NodeType.event
        try moveBlock(pageId: pageId, from: from, to: to, shown: document ? nil : BlockRuns.shownOnListPage)
    }

    /// What came of letting a carried row go.
    public enum Dropped: Equatable, Sendable {
        case moved
        /// Where it was, or among its own children.
        case unchanged
        /// The page is not the one that was on the screen. Nothing was written.
        case changed
    }

    /// The same, for a page that was on the screen as `seen` while the row was carried. The numbers mean
    /// lines of that page, so they are used on no other.
    ///
    /// `shown`, when only some of the lines were drawn: which they were, and `to` is counted in them.
    public func moveRow(pageId: String, from: Int, to: Int, among shown: [Int]? = nil, of seen: [Block]) throws -> Dropped {
        var came = Dropped.changed
        _ = try editPage(pageId, change: .structural) { page in
            guard page.blocks == seen, seen.indices.contains(from) else { return page }
            let drawn = shown.map(Set.init)
            let slot = drawn.map { rows in BlockRuns.slotAmong(seen, from: from, to: to, shownAt: rows.contains) } ?? to
            var p = page
            p.blocks = BlockRuns.normalized(BlockRuns.move(seen, from: from, to: slot))
            came = p.blocks == seen ? .unchanged : .moved
            return p
        }
        return came
    }

    public func writeInk(_ nodeId: String, _ strokes: [Data]) throws {
        try guardWritable()
        try locked { try store.saveInk(nodeId, strokes) }
        onChange(.ink)
    }

    public func saveImage(_ id: String, _ bytes: Data) throws {
        try guardWritable()
        try locked { try store.saveImage(id, bytes) }
    }

    public func setArchiveAfterDays(_ days: Int) throws {
        try guardWritable()
        try locked {
            guard var manifest = store.readManifest() else { return }
            manifest.archiveAfterDays = days
            try store.saveManifest(manifest)
        }
        onChange(.edit)
    }

    public func appendFocus(_ line: String, month: String) throws {
        try guardWritable()
        try locked { try store.logFocus(line, month: month) }
        onChange(.edit)
    }

    /// The opening row of a session, as `FocusRepository.startSession` makes it: `by` is the login a
    /// task's `by:` is stamped with, and nil in the same places.
    public func newSession(id: String, nodeId: String, startedAt: Int64, plannedSecs: Int, device: String?) -> FocusSession {
        FocusSession(id: id, nodeId: nodeId, startedAt: startedAt, plannedSecs: plannedSecs, by: signedIn(), device: device)
    }

    /// Starts a session: its opening line, and the task marked in progress. You cannot be focusing on
    /// something you have not started, whichever screen or widget began it (`App.kt` watches the
    /// clock and calls `setInProgress`). The reverse does not hold.
    public func startSession(id: String, nodeId: String, startedAt: Int64, plannedSecs: Int, device: String?) throws -> FocusSession {
        let row = newSession(id: id, nodeId: nodeId, startedAt: startedAt, plannedSecs: plannedSecs, device: device)
        try appendFocus(row.line, month: row.monthKey)
        // A task with no line here has nothing to mark, and that must not lose the session.
        if locate(taskId: nodeId) != nil { try setInProgress(nodeId, true) }
        return row
    }

    /// The row a closing line is made from — `FocusRepository.endSession` copies the session as the
    /// log has it, so `by` and the device it started on are kept. `clock` is what the caller still
    /// knows, used when the log has no such line.
    public func closingRow(_ clock: FocusSession, device: String?) -> FocusSession {
        if let logged = FocusLedger.read(store).first(where: { $0.id == clock.id }) { return logged }
        var row = clock
        row.by = row.by ?? signedIn()
        row.device = row.device ?? device
        return row
    }

    /// "Stop it here": closes another device's session now, as though it had been stopped there —
    /// `FocusRepository.stopElsewhere`. `SessionHome` says which writer. Its
    /// device finds the closing line on its next sync and stops its own clock.
    /// False when this workspace's log has no such session, and then nothing is written.
    @discardableResult
    public func stopElsewhere(_ session: FocusSession, now: Int64) throws -> Bool {
        guard let logged = FocusLedger.read(store).first(where: { $0.id == session.id }) else { return false }
        let row = FocusLedger.settle(logged, actualSecs: FocusLock.credit(session, now: now), outcome: FocusOutcome.stopped, now: now)
        try appendFocus(row.line, month: row.monthKey)
        return true
    }

    /// Re-homes a task line onto another list's page (its own page, if any, moves parent too).
    ///
    /// **One workspace.** A writer owns one store, so a destination that lives in another
    /// repository is refused rather than attempted: `editPage` on a page this store does not have
    /// would invent one here and leave the task in neither place a person can reach. Moving between
    /// workspaces is a copy-then-delete across two stores — Android's `Workspaces.moveAcross` — and
    /// nothing offers it here yet.
    /// A write aimed at something this workspace does not hold.
    ///
    /// It used to be a silent `return`, and that is how an edit disappears: the picker offered a
    /// name, the line carried it, the write ran against the wrong store, found nothing, and said
    /// nothing — leaving a task with an empty assignee and no error anywhere to explain it. A write
    /// that cannot find its target is a bug in the caller, and the only way that becomes visible is
    /// if it is loud.
    public struct NotHere: Error, CustomStringConvertible {
        public let what: String, id: String
        public var description: String { "no \(what) with id \(id) in this workspace" }
    }

    /// A page whose file says it is another page: see `WorkspaceStore.ownPage`.
    public struct Misfiled: Error, CustomStringConvertible {
        public let description = "Not saved: this page's file says it is another page"
    }

    /// A move whose destination is not in this writer's workspace.
    public struct MoveRefused: Error, CustomStringConvertible {
        public let reason: String
        public var description: String { reason }
    }

    public func moveTask(_ taskId: String, toList listId: String) throws {
        try guardWritable()
        // One hold of the lock from finding the line to removing it, or a sync in between moves the
        // lines and another one is taken. Written there before it is taken from here, as `reparent` does.
        try locked {
            guard store.ownPage(listId) != nil else {
                if store.readPage(listId) != nil { throw Misfiled() }
                throw MoveRefused(reason: "that list is in another workspace")
            }
            guard let (home, i) = locate(taskId: taskId, notOn: listId),
                  let line = store.ownPage(home)?.blocks[safeIndex: i] else { return }
            try rehome([Leaving(page: home, at: [i], lines: [line.strippingRaw], heads: 1)], to: listId)
        }
    }

    // MARK: several lines at once

    /// What `editTextRange` does to the words a page selection covers.
    public enum RangeEdit { case delete, highlight, underline }

    /// Which page each line is on, by the id the index knows it by. A numbered id the screen held is
    /// on the page it names, whether or not that page still has so many lines.
    private func homes(_ pages: [PageDoc], _ seen: [String: LineRef]?) -> [String: String] {
        var home: [String: String] = [:]
        for page in pages { for (i, b) in page.blocks.enumerated() { home[Self.lineId(b, page.id, i)] = page.id } }
        for id in (seen ?? [:]).keys {
            if let cut = id.lastIndex(of: "~"), pages.contains(where: { KText.same($0.id, String(id[..<cut])) }) { home[id] = String(id[..<cut]) }
        }
        return home
    }

    /// What the index calls each line of a page, in order.
    public static func lineIds(_ page: PageDoc) -> [String] {
        page.blocks.indices.map { lineId(page.blocks[$0], page.id, $0) }
    }

    /// A page as a screen holds it, for the calls that change several lines at once.
    public static func seen(on page: PageDoc) -> [String: LineRef] {
        var out: [String: LineRef] = [:]
        for (i, id) in lineIds(page).enumerated() where out[id] == nil { out[id] = LineRef(page.blocks[i], at: i) }
        return out
    }

    private static func lineId(_ b: Block, _ pageId: String, _ index: Int) -> String {
        switch b {
        case let .task(t) where !t.id.isEmpty: return t.id
        case let .event(e) where !e.id.isEmpty: return e.id
        case let .ink(id, _, _): return id
        default: return WorkspaceIndex.blockId(pageId: pageId, index: index)
        }
    }

    private static func position(of id: String, on page: PageDoc, _ seen: [String: LineRef]?) -> Int? {
        positions([id], on: page, seen).first
    }

    /// Where the lines `ids` name are on `page` now.
    ///
    /// A task, an event or a drawing is found by its own name. Every other line is named by its
    /// number, which a sync changes under an open screen, so with `seen` (what the screen held, by
    /// the same ids) it is found by what it said, nearest to where it was, each line once. One that
    /// has gone, changed or was never described is left out. Without `seen` the number is believed,
    /// as Android does.
    static func positions(_ ids: [String], on page: PageDoc, _ seen: [String: LineRef]?) -> Set<Int> {
        guard let seen else {
            return Set(ids.compactMap { id in page.blocks.indices.first { KText.same(lineId(page.blocks[$0], page.id, $0), id) } })
        }
        var out = Set<Int>(), numbered: [LineRef] = []
        for id in ids {
            if let i = page.blocks.indices.first(where: { ownName(page.blocks[$0]).map { KText.same($0, id) } ?? false }) { out.insert(i) }
            else if let ref = seen[id], ref.id.isEmpty { numbered.append(ref) }
        }
        for ref in numbered.sorted(by: { $0.index < $1.index }) {
            let free = page.blocks.indices.filter { !out.contains($0) && ownName(page.blocks[$0]) == nil && ref.says(page.blocks[$0]) }
            if let i = free.min(by: { abs($0 - ref.index) < abs($1 - ref.index) }) { out.insert(i) }
        }
        return out
    }

    static func ownName(_ b: Block) -> String? {
        switch b {
        case let .task(t) where !t.id.isEmpty: return t.id
        case let .event(e) where !e.id.isEmpty: return e.id
        case let .ink(id, _, _): return id
        default: return nil
        }
    }

    /// `nodeIds` grouped by the page whose lines they are, in the order the pages are first named.
    private func byHomePage(_ nodeIds: [String], _ home: [String: String]) -> [(page: String, ids: [String])] {
        var order: [String] = [], ids: [String: [String]] = [:], seen = Set<String>()
        for id in nodeIds where seen.insert(id).inserted {
            guard let page = home[id] else { continue }
            if ids[page] == nil { order.append(page) }
            ids[page, default: []].append(id)
        }
        return order.map { ($0, ids[$0]!) }
    }

    /// The lines leaving one page: where they are on it, and what they look like set flush left.
    struct Leaving { let page: String; let at: Set<Int>; let lines: [Block]; let heads: Int }

    /// What a move of `nodeIds` to `targetId` would take: each line with what is indented under it,
    /// in page order. A page cannot go inside itself, so the destination and everything it sits
    /// within stay, and so does a line that would carry one of those along under it (Android moves
    /// that one, into its own contents).
    func pick(_ nodeIds: [String], _ targetId: String?, _ seen: [String: LineRef]?) -> [Leaving] {
        // The destination first, so a line that is on another page too is known by that one: a move
        // that stopped half way left it on both.
        let pages = store.ownPages().sorted { $0.id == targetId && $1.id != targetId }
        let home = homes(pages, seen)
        var pinned = Set<String>(), up = targetId
        while let id = up, pinned.insert(id).inserted { up = home[id] ?? store.readPage(id)?.parent }
        return byHomePage(nodeIds.filter { !pinned.contains($0) }, home).compactMap { group in
            guard group.page != targetId, let page = store.ownPage(group.page) else { return nil }
            var at = Set<Int>(), lines: [Block] = [], heads = 0
            // In the page's order, so a line already inside a run that is going is seen as such.
            for from in Self.positions(group.ids, on: page, seen).sorted() {
                if at.contains(from) { heads += 1; continue }
                let run = from..<BlockRuns.end(page.blocks, from)
                if run.contains(where: { pinned.contains(Self.lineId(page.blocks[$0], page.id, $0)) }) { continue }
                heads += 1
                let base = page.blocks[from].indent
                for i in run { at.insert(i); lines.append(page.blocks[i].shifted(by: -base)) }
            }
            return at.isEmpty ? nil : Leaving(page: group.page, at: at, lines: lines, heads: heads)
        }
    }

    /// Makes sure `parentId` can be written to: a list, a page, or a task or event that has never
    /// held anything and so has no file yet.
    func openPage(_ parentId: String) throws -> Bool {
        if store.ownPage(parentId) != nil { return true }
        guard let (home, type) = locateLine(parentId) else { return false }
        try ensurePage(parentId, parent: home, type: type)
        return store.ownPage(parentId) != nil
    }

    // MARK: the halves of a move, for `WorkspaceMove`, which holds the lock across all of them

    func locked<T>(_ body: () throws -> T) rethrows -> T { try lock.withLock(body) }

    /// Whether lines can be put on `parentId`: it has a page, or can be given one. Throws when its file
    /// says it is another page.
    func canOpen(_ parentId: String) throws -> Bool {
        if store.ownPage(parentId) != nil { return true }
        if store.readPage(parentId) != nil { throw Misfiled() }
        return locateLine(parentId) != nil
    }

    /// The lines onto `targetId`, then the pages they own (their `parent`), then off where they were.
    /// The caller holds the lock. One that fails before a line has been taken puts the rest back.
    private func rehome(_ picked: [Leaving], to targetId: String) throws {
        var copies = WorkspaceMove.Copies(store: store)
        do {
            let lines = picked.flatMap(\.lines)
            try copies.put(lines, on: targetId, by: self)
            try copies.hang(lines, under: targetId, by: self)
            try strike(picked[0])
        } catch {
            copies.undo()
            throw error
        }
        defer { onChange(.structural) }     // also when a later page could not be written
        try picked.dropFirst().forEach(strike)
    }

    /// `page` with `lines` at the end, less those a move that stopped half way has already put there.
    ///
    /// **Only an id says that.** A line with one is left out when the same line, by its id and its words,
    /// is there. One without always arrives, though a page may already say the same: that is the
    /// ordinary case, `lines` are about to be struck where they were, and a line twice after a crash is
    /// better than one lost. What is indented under a line that is there goes in under it, not under
    /// whatever is last.
    static func arrivals(_ page: [Block], _ lines: [Block]) -> [Block] {
        var out: [Block] = page, i = 0
        while i < lines.count {
            let run: [Block] = Array(lines[i..<BlockRuns.end(lines, i)])
            i += run.count
            let had = Set(out.compactMap(asArrived))
            let fresh: [Block] = run.filter { line in asArrived(line).map { !had.contains($0) } ?? true }
            guard let head = asArrived(run[0]), let at = out.firstIndex(where: { asArrived($0) == head }) else {
                out += fresh
                continue
            }
            let shift = out[at].indent - run[0].indent
            out.insert(contentsOf: fresh.map { $0.shifted(by: shift) }, at: BlockRuns.end(out, at))
        }
        return out
    }

    /// A line with an id as it reads flush left, to tell it from another line with that id.
    static func asArrived(_ line: Block) -> String? { ownName(line).map { _ in PageCodec.encodeBlock(line.strippingRaw.withIndent(0)) } }

    /// Takes lines off their page, by number. The caller holds the lock and has just read the numbers.
    func strike(_ leaving: Leaving) throws {
        // Read again: the pages the moved lines own have been written since.
        guard var page = store.ownPage(leaving.page) else { return }
        page.blocks = page.blocks.enumerated().filter { !leaving.at.contains($0.offset) }.map(\.element)
        try save(page)
    }

    /// The time set aside for tasks that have just been deleted goes with them, as `removeBlock` has
    /// it (`dropSittings`, which is this build's own). The caller holds the lock.
    @discardableResult
    private func dropSittings(of gone: Set<String>) throws -> Bool {
        if gone.isEmpty { return false }
        var left: [Block] = []
        // Once for all of them, and also for those taken off when a later page cannot be written.
        defer { if !left.isEmpty { store.dropFiles(of: left) } }
        for var page in store.ownPages() {
            let kept = page.blocks.filter { b in
                if case let .event(e) = b, let task = e.forTaskId { return !gone.contains(task) }
                return true
            }
            if kept.count == page.blocks.count { continue }
            let leaving = page.blocks.filter { b in !kept.contains(b) }
            page.blocks = kept
            try save(page)
            left += leaving
        }
        return !left.isEmpty
    }

    /// Moves several lines to the end of another page of this workspace, as one thing, and says how
    /// many of those asked for went. Each takes what is indented under it, they arrive in the order
    /// they were in, and every file is written once: the destination first, so that being stopped
    /// part-way leaves a line in two places rather than in none.
    ///
    /// Nothing is struck when the destination has no page and can have none; Android strikes then.
    @discardableResult
    public func moveLines(_ nodeIds: [String], seen: [String: LineRef], to targetId: String) throws -> Int {
        try move(nodeIds, seen: seen, to: targetId)
    }

    @discardableResult
    func moveLines(_ nodeIds: [String], to targetId: String) throws -> Int { try move(nodeIds, seen: nil, to: targetId) }

    func move(_ nodeIds: [String], seen: [String: LineRef]?, to targetId: String) throws -> Int {
        try guardWritable()
        lock.lock(); defer { lock.unlock() }
        let picked = pick(nodeIds, targetId, seen)
        if try picked.isEmpty || !canOpen(targetId) { return 0 }
        try rehome(picked, to: targetId)
        return picked.reduce(0) { $0 + $1.heads }
    }

    /// Deletes several lines and the files each one owns: a selection's Delete. Only the lines asked
    /// for; what sat indented under one stays, brought back to a legal depth in the same write. Every
    /// id is found on its page before anything changes, since a line without a name is known by its
    /// number. Returns how many lines went.
    @discardableResult
    public func removeLines(_ nodeIds: [String], seen: [String: LineRef]) throws -> Int { try remove(nodeIds, seen: seen) }

    @discardableResult
    func removeLines(_ nodeIds: [String]) throws -> Int { try remove(nodeIds, seen: nil) }

    private func remove(_ nodeIds: [String], seen: [String: LineRef]?) throws -> Int {
        try guardWritable()
        lock.lock(); defer { lock.unlock() }
        var removed: [Block] = [], stopped: Error?
        // Also when a later page could not be written: the earlier ones have changed.
        defer { if !removed.isEmpty { onChange(.structural) } }
        for group in byHomePage(nodeIds, homes(store.ownPages(), seen)) {
            guard var page = store.ownPage(group.page) else { continue }
            let at = Self.positions(group.ids, on: page, seen)
            if at.isEmpty { continue }
            let gone = at.sorted().map { page.blocks[$0] }
            page.blocks = BlockRuns.normalized(page.blocks.enumerated().filter { !at.contains($0.offset) }.map(\.element))
            do { try save(page) } catch { stopped = error; break }
            removed += gone
        }
        // The files second, and once: a stop between leaves an orphaned page, never a line naming nothing.
        if !removed.isEmpty { try dropSittings(of: store.dropFiles(of: removed)) }
        if let stopped { throw stopped }
        return removed.count
    }

    /// Ticks every open task among `nodeIds`, one write per page: a selection's Done. What is not a
    /// task, or is done already, is passed over rather than restamped. Returns how many were ticked.
    @discardableResult
    public func completeTasks(_ nodeIds: [String], seen: [String: LineRef], today: LocalDate = .today()) throws -> Int {
        try tick(nodeIds, seen: seen, today: today)
    }

    @discardableResult
    func completeTasks(_ nodeIds: [String], today: LocalDate = .today()) throws -> Int { try tick(nodeIds, seen: nil, today: today) }

    private func tick(_ nodeIds: [String], seen: [String: LineRef]?, today: LocalDate) throws -> Int {
        try guardWritable()
        lock.lock(); defer { lock.unlock() }
        var ticked = 0
        for group in byHomePage(nodeIds, homes(store.ownPages(), seen)) {
            guard var page = store.ownPage(group.page) else { continue }
            var here = 0
            for i in Self.positions(group.ids, on: page, seen) {
                guard case var .task(t) = page.blocks[i], t.status != .done else { continue }
                t.status = .done; t.doneAt = today; t.startedBy = []
                page.blocks[i] = .task(t)
                here += 1
            }
            if here == 0 { continue }
            try save(page)
            ticked += here
        }
        if ticked > 0 { onChange(.structural) }
        return ticked
    }

    /// Several lines as markdown, for the clipboard: a selection's Copy, in page order. Writes
    /// nothing.
    public func copyLines(_ nodeIds: [String], seen: [String: LineRef]) -> String { copy(nodeIds, seen: seen) }

    func copyLines(_ nodeIds: [String]) -> String { copy(nodeIds, seen: nil) }

    private func copy(_ nodeIds: [String], seen: [String: LineRef]?) -> String {
        lock.lock(); defer { lock.unlock() }
        var out = ""
        for group in byHomePage(nodeIds, homes(store.ownPages(), seen)) {
            guard let page = store.ownPage(group.page) else { continue }
            let at = Self.positions(group.ids, on: page, seen).sorted()
            let text = PageText.clipboard(at.map { page.blocks[$0] })
            if !text.isEmpty { out += text + "\n" }
        }
        return PageText.trimNewlines(out)
    }

    /// Both ends of a range on the one page they must share, or nil.
    private func resolveRange(_ startId: String, _ startOffset: Int, _ endId: String, _ endOffset: Int, _ seen: [String: LineRef]?)
        -> (page: PageDoc, from: PageText.Point, to: PageText.Point)? {
        let home = homes(store.ownPages(), seen)
        guard let id = home[startId], home[endId] == id, let page = store.ownPage(id),
              let i = Self.position(of: startId, on: page, seen), let j = Self.position(of: endId, on: page, seen) else { return nil }
        if let seen {
            // Every line from one end to the other must be the one the screen saw, words and all: the
            // offsets count into those words, and a line that arrived in between was never selected.
            guard let a = seen[startId], let b = seen[endId] else { return nil }
            let held = seen.filter { home[$0.key] == id && (min(a.index, b.index)...max(a.index, b.index)).contains($0.value.index) }
                .map(\.value).sorted { $0.index < $1.index }
            let now = page.blocks[min(i, j)...max(i, j)]
            guard held.count == now.count, zip(held, now).allSatisfy({ $0.says($1) }) else { return nil }
        }
        return (page, PageText.Point(block: i, offset: startOffset), PageText.Point(block: j, offset: endOffset))
    }

    /// Words selected across blocks of one page, as markdown: the text selection's Copy. Offsets are
    /// UTF-16 offsets into the stored text.
    public func copyTextRange(startId: String, startOffset: Int, endId: String, endOffset: Int, seen: [String: LineRef]) -> String {
        copyRange(startId, startOffset, endId, endOffset, seen)
    }

    func copyTextRange(startId: String, startOffset: Int, endId: String, endOffset: Int) -> String {
        copyRange(startId, startOffset, endId, endOffset, nil)
    }

    private func copyRange(_ startId: String, _ startOffset: Int, _ endId: String, _ endOffset: Int, _ seen: [String: LineRef]?) -> String {
        lock.lock(); defer { lock.unlock() }
        guard let r = resolveRange(startId, startOffset, endId, endOffset, seen) else { return "" }
        return PageText.clipboard(PageText.copy(r.page.blocks, r.from, r.to))
    }

    /// Deletes, highlights or underlines words selected across blocks of one page, in one write. A
    /// delete takes the files of whatever it removes whole. True when the page changed.
    @discardableResult
    public func editTextRange(startId: String, startOffset: Int, endId: String, endOffset: Int, seen: [String: LineRef],
                              edit: RangeEdit) throws -> Bool {
        try editRange(startId, startOffset, endId, endOffset, seen, edit)
    }

    @discardableResult
    func editTextRange(startId: String, startOffset: Int, endId: String, endOffset: Int, edit: RangeEdit) throws -> Bool {
        try editRange(startId, startOffset, endId, endOffset, nil, edit)
    }

    private func editRange(_ startId: String, _ startOffset: Int, _ endId: String, _ endOffset: Int, _ seen: [String: LineRef]?,
                           _ edit: RangeEdit) throws -> Bool {
        try guardWritable()
        lock.lock(); defer { lock.unlock() }
        guard let r = resolveRange(startId, startOffset, endId, endOffset, seen) else { return false }
        var page = r.page, removed: [Block] = []
        let next: [Block]
        switch edit {
        case .delete:
            let deleted = PageText.delete(page.blocks, r.from, r.to)
            next = deleted.blocks; removed = deleted.removed
        case .highlight: next = PageText.mark(page.blocks, r.from, r.to, .highlight)
        case .underline: next = PageText.mark(page.blocks, r.from, r.to, .underline)
        }
        let kept = BlockRuns.normalized(next)
        if kept == page.blocks { return false }
        page.blocks = kept
        try save(page)
        defer { onChange(.structural) }
        try dropSittings(of: store.dropFiles(of: removed))
        return true
    }

    // MARK: smart lists and labels

    public func writeSmartList(_ def: SmartListDef) throws {
        try guardWritable(); try locked { try store.saveSmartList(def) }; onChange(.structural)
    }

    /// `WorkspaceReconciler.idFor`: a label's id is its workspace and its lowercased name, minted
    /// here and nowhere else, and recomputed on read — the id in the file is a cache of this.
    public static func labelId(workspace: String, name: String) -> String { "\(workspace):label:\(KText.lowercase(name))" }

    /// `labels.json` with every name said once, as this write is about to build on it.
    private func registry() -> [LabelDef] {
        let had = store.readLabels()
        return LabelRegistry.merged(workspaceId: store.id, had) ?? had
    }

    /// `WorkspaceWriter.upsertLabel`: the entry for this name is replaced **where it is**, under this
    /// workspace's id for the name whatever id the caller brought, and keeps the spelling the tag was
    /// first written with; only the colour is news. A name the file does not have goes at the end.
    public func upsertLabel(_ label: LabelDef) throws {
        try guardWritable()
        try locked {
            var mine = label
            mine.id = Self.labelId(workspace: store.id, name: LabelCanon.key(label.name))
            var had = registry()
            let key = LabelCanon.key(label.name)
            if let i = had.firstIndex(where: { KText.same(LabelCanon.key($0.name), key) }) {
                mine.name = had[i].name; had[i] = mine
            } else {
                had.append(mine)
            }
            try store.saveLabels(had)
        }
        onChange(.edit)
    }

    /// The one door a tag is made through — `LabelRepository.getOrCreate`. The name is made one word
    /// (`LabelCanon.wordFor`); a tag the registry already knows, in any case, is left exactly as it
    /// is, so this writes nothing. Returns the spelling the tag has, or nil for a name with nothing
    /// usable in it.
    ///
    /// A new label is written **with** a colour, not with none: on Android a stored nil is a choice —
    /// the neutral chip somebody picked — so one made without came out grey on every other device. It
    /// is the colour fewest labels wear (`WorkspaceIndex.freshColour`), counted over `known`, or over
    /// this workspace's own labels where the caller has no index.
    @discardableResult
    public func upsertLabel(_ name: String, color: Int64? = nil, known: WorkspaceIndex? = nil) throws -> String? {
        let word = LabelCanon.wordFor(name)
        if word.isEmpty { return nil }
        // Without the lock for a tag that is there, which writes nothing; then again with it.
        if let known = LabelRegistry.find(registry(), word) { return known.name }
        try guardWritable()
        let met: String? = try locked {
            let had = registry()
            if let known = LabelRegistry.find(had, word) { return known.name }
            let id = Self.labelId(workspace: store.id, name: LabelCanon.key(word))
            let hue = color ?? (known ?? WorkspaceIndex()).freshColour(for: word, registry: had)
            try store.saveLabels(had + [LabelDef(id: id, name: word, color: hue)])
            return nil
        }
        if let met { return met }
        onChange(.edit)
        return word
    }

    /// Puts a tag somebody typed on a task, in the spelling `known` has for it, and registers it —
    /// `LabelRepository.getOrCreate` then `attach`.
    public func attachLabel(_ taskId: String, _ typed: String, known: WorkspaceIndex) throws {
        guard let name = known.attaching([typed], to: []).first else { return }
        try editTask(taskId) { var x = $0; if !x.labels.contains(where: { KText.same($0, name) }) { x.labels.append(name) }; return x }
        try upsertLabel(name, known: known)
    }

    /// Recolours a label — `LabelRepository.setColor`, which writes `upsertLabel` with the label's
    /// own id and the registry's spelling of its name. Nil is the neutral chip, never "pick one for
    /// me". A tag the registry has not heard of yet (it is only on lines) is added with the colour.
    public func setLabelColor(_ name: String, _ color: Int64?) throws {
        try upsertLabel(LabelDef(id: Self.labelId(workspace: store.id, name: name), name: name, color: color))
    }

    /// Removes a label from the workspace **and** the tag from every task line carrying it —
    /// `WorkspaceWriter.deleteLabel`. Both halves, or it comes back: the reconciler derives a label
    /// from any `#tag` on a line, so forgetting the lines leaves a label that reappears on the next
    /// reindex. Case-insensitive, like Android's. Returns how many lines it changed.
    @discardableResult
    public func deleteLabel(_ name: String) throws -> Int {
        try guardWritable()
        func matches(_ s: String) -> Bool { KText.same(LabelCanon.key(s), LabelCanon.key(name)) }
        var stripped = 0
        defer { if stripped > 0 { onChange(.structural) } }
        // The lines first: stopped part-way, it is still a label, and can be deleted again.
        try locked {
            for page in store.ownPages() {
                var here = 0
                var p = page
                p.blocks = page.blocks.map { b in
                    guard case var .task(t) = b, t.labels.contains(where: matches) else { return b }
                    here += 1
                    // Written from the block, not from the bytes it was read as — those still hold the tag.
                    t.labels.removeAll(where: matches); t.raw = nil
                    return .task(t)
                }
                if here == 0 { continue }
                p.modifiedAt = Date(); p.device = device
                try store.savePage(p)
                stripped += here
            }
            try store.saveLabels(store.readLabels().filter { !matches($0.name) })
        }
        if stripped == 0 { onChange(.structural) }
        return stripped
    }

    // MARK: archive — finished tasks leave on a threshold, and can come back

    /// A DONE task finished before `before` with no unfinished children leaves its page: the line is
    /// appended to archive/<pageId>.md and its own page moves to archive/pages/. Returns how many lines
    /// moved.
    ///
    /// Each step only once the one before it is on disk: the line there, then gone from here, then its
    /// page. So a sweep that stops anywhere leaves a line in two places or a page that no line names,
    /// never either in none, and the next sweep finishes it (`finishSweep`).
    ///
    /// A line with an id takes the place of an older one with that id in the archive: one left by a
    /// sweep that stopped, whatever it said then. One without an id is always added, since the archive
    /// saying the same proves nothing; after a stop it can be there twice.
    ///
    /// A task stays when the archive already holds a different page of its id, when its page has open
    /// work on it that the caller's index has not seen, and when its id is on another line too: a line
    /// copied by hand carries the id along, and the page is then that line's as well. While a page
    /// cannot be read nobody can say which ids those are, so nothing is swept. The same goes for a line
    /// with the id of a list, which is no line's to take.
    ///
    /// `hasUnfinishedChildren` is asked with the lock held, and must not take it. The app's looks in its
    /// index, which is memory.
    public func archiveFinished(before: LocalDate, hasUnfinishedChildren: (String) -> Bool) throws -> Int {
        try guardWritable()
        var moved = 0, changed = false
        defer { if changed { onChange(.structural) } }
        try locked {
            guard let pages = store.everyPage() else { return }
            var named: [String: Int] = [:], standing = Set<String>(), unnamed: [String: [PageDoc]] = [:]
            for page in pages {
                if !WorkspaceStore.canBelongToALine(page) { standing.insert(page.id) }
                for line in page.blocks { if let name = Self.ownName(line) { named[name, default: 0] += 1 } }
            }
            for page in pages where page.type == NodeType.task && named[page.id] == nil {
                if let parent = page.parent { unnamed[parent, default: []].append(page) }
            }
            func open(_ id: String) -> Bool { hasUnfinishedChildren(id) || hasOpenWork(id) }

            for id in pages.map(\.id) {
                // Read again: it may have gone to the archive with the line that names it.
                guard var page = store.ownPage(id) else { continue }
                try finishSweep(id, unnamed[id] ?? [], open) { changed = true }
                var leaving: [TaskRef] = [], kept: [Block] = []
                for (i, b) in page.blocks.enumerated() {
                    if case let .task(t) = b, t.status == .done, let d = t.doneAt, d < before, !open(Self.lineId(b, id, i)),
                       t.id.isEmpty || (named[t.id] == 1 && !standing.contains(t.id) && store.canArchive(t.id)) { leaving.append(t) }
                    else { kept.append(b) }
                }
                if leaving.isEmpty { continue }
                let going = Set(leaving.map(\.id).filter { !$0.isEmpty })
                var lines: [String] = try store.archivedLines(id).filter { line in
                    Self.ownName(PageCodec.decodeBlock(line)).map { !going.contains($0) } ?? true
                }
                for task in leaving { lines.append(PageCodec.encodeBlock(.task(task))) }
                try store.saveArchivedLines(id, lines)
                changed = true      // and is to be synced, also when the next step stops
                page.blocks = kept
                try save(page)
                moved += leaving.count
                for t in leaving { try store.moveToArchive(t.id) }
            }
        }
        return moved
    }

    /// Takes away those of `unnamed`, pages no line names, whose line went from `pageId` to the archive:
    /// a sweep stopped between the two. Not one with open work on it, which came from another device
    /// since.
    private func finishSweep(_ pageId: String, _ unnamed: [PageDoc], _ open: (String) -> Bool, _ changed: () -> Void) throws {
        if unnamed.isEmpty { return }
        let archived = Set(try store.archivedLines(pageId).compactMap { Self.ownName(PageCodec.decodeBlock($0)) })
        for id in unnamed.map(\.id) where archived.contains(id) && store.canArchive(id) && !open(id) {
            try store.moveToArchive(id)
            changed()
        }
    }

    private func hasOpenWork(_ id: String) -> Bool {
        store.readPage(id)?.blocks.contains { if case let .task(t) = $0 { return t.status != .done }; return false } ?? false
    }

    /// Brings archived tasks back: `which` are ids, or whole lines as the archive holds them, since a
    /// line written by hand has no id, and two with one id may say different things. Lines that are the
    /// same in every word are put back together. Returns how many left the archive.
    ///
    /// The steps of `archiveFinished` the other way: the task's own page, then its line, and the archive
    /// lets go last. Asked again after stopping part-way, it finishes: the line on the page with the id
    /// and the words of the archived one is that one. A line with no id can come back twice then.
    ///
    /// **A task that is live stays in the archive as it is**, line and page: when its id is on a line of
    /// any page (saying something else, if that is the page it goes back to), or its live page is not the
    /// archived one. Of several archived lines with one id, the last comes back.
    public func restoreArchived(pageId: String, which: Set<String>) throws -> Int {
        try guardWritable()
        var changed = false
        defer { if changed { onChange(.structural) } }
        return try locked {
            let archived: [(line: String, block: Block)] = try store.archivedLines(pageId).map { ($0, PageCodec.decodeBlock($0)) }
            guard !archived.isEmpty, try canOpen(pageId), var page = store.ownPage(pageId) else { return 0 }
            // While a page cannot be read nobody can say that a task is not on it.
            guard let pages = store.everyPage() else { throw MoveRefused(reason: "not put back: a page here could not be read, and it may have the task") }
            var here = Set<String>(), live = Set<String>()
            for other in pages {
                for line in other.blocks {
                    guard let id = Self.ownName(line) else { continue }
                    live.insert(id)
                    if other.id == pageId { here.insert(PageCodec.encodeBlock(line)) }
                }
            }

            var back: [Block] = [], staying: [String] = [], ids: [String: String] = [:]
            // From the end, for the last of each id.
            for (line, block) in archived.reversed() {
                guard case let .task(t) = block, which.contains(line) || (!t.id.isEmpty && which.contains(t.id)) else {
                    staying.append(line); continue
                }
                if t.id.isEmpty { back.append(block); continue }
                let said: String = PageCodec.encodeBlock(block)
                if let chosen = ids[t.id] {
                    // The same line twice is one line.
                    if chosen != said { staying.append(line) }
                } else if (live.contains(t.id) && !here.contains(said)) || !store.canArchive(t.id) {
                    staying.append(line)
                } else {
                    ids[t.id] = said
                    if !live.contains(t.id) { back.append(block) }
                }
            }
            let gone = archived.count - staying.count
            if gone == 0 { return 0 }

            changed = true      // from here on, also when it stops
            for id in ids.keys.sorted() { try store.restoreFromArchive(id) }
            if !back.isEmpty {
                page.blocks += back.reversed()
                try save(page)
            }
            try store.saveArchivedLines(pageId, staying.reversed())
            return gone
        }
    }

    public func archivedCount() -> Int { store.archivedPageIds().reduce(0) { $0 + store.readArchivedLines($1).count } }

    public func renamePage(_ id: String, _ title: String) throws {
        try guardWritable()
        let name = OneLine.spaces(title)
        var changed = false
        defer { if changed { onChange(.edit) } }
        // One lock over both, and the group's line first: a list in a group goes by the name there, so the
        // page alone with the new one would be a rename nobody sees, and one a later move takes back.
        try locked {
            guard var page = store.ownPage(id) else {
                if store.readPage(id) != nil { throw Misfiled() }
                return
            }
            if !WorkspaceStore.canBelongToALine(page), let parent = page.parent, var group = store.ownPage(parent), group.type == NodeType.group {
                let blocks: [Block] = group.blocks.map { b in
                    guard case var .task(t) = b.strippingRaw, t.id == id else { return b }
                    t.title = name
                    return .task(t)
                }
                if blocks != group.blocks { group.blocks = blocks; try save(group); changed = true }
            }
            if page.title != name { page.title = name; try save(page); changed = true }
        }
    }

    /// Files a list or a view in a group of this workspace, or back at the top level with nil:
    /// `NodeRepository.moveToGroup`.
    ///
    /// As on Android (`WorkspaceWriter.reparent`) a list in a group is named twice: by `parent:` on its
    /// own page and by a task line with its id on the group's. Android leaves that line without words,
    /// and the list then has no name there; this writes the name. The line first and the page after it,
    /// since the page decides where the list is and a line with nothing behind it changes nothing.
    public func moveToGroup(_ id: String, _ groupId: String?) throws {
        try guardWritable()
        let moved: Bool = try locked {
            guard var page = store.ownPage(id) else {
                if store.readPage(id) != nil { throw Misfiled() }
                throw NotHere(what: "list", id: id)
            }
            guard page.type == NodeType.list || page.type == NodeType.smartList else { throw MoveRefused(reason: "only a list goes in a group") }
            if page.parent == groupId { return false }
            let old = page.parent
            if let name = groupedName(of: id, in: old) { page.title = name }
            if let groupId {
                guard var group = store.ownPage(groupId), group.type == NodeType.group else {
                    throw MoveRefused(reason: "that group is in another workspace")
                }
                group.blocks.removeAll { Self.ownName($0) == id }
                group.blocks.append(.task(TaskRef(id: id, title: OneLine.spaces(page.title ?? ""))))
                try save(group)
            }
            page.parent = groupId
            try save(page)
            try unfile(id, keeping: groupId)
            return true
        }
        if moved { onChange(.structural) }
    }

    /// The name a group's line gives the list `id`, when it gives one.
    private func groupedName(of id: String, in groupId: String?) -> String? {
        guard let groupId, let group = store.ownPage(groupId), group.type == NodeType.group else { return nil }
        for case let .task(t) in group.blocks where t.id == id && !KText.isBlank(t.title) { return t.title }
        return nil
    }

    /// Takes the lines that file the list `id` off every group's page but `kept`'s: a merge, or a move that
    /// could not be finished, leaves one on a group the list is no longer in. The id on the line is the
    /// list's, whose own page is what holds it, so nothing but its place goes. The caller holds the lock.
    private func unfile(_ id: String, keeping kept: String?) throws {
        for var group in store.ownPages() where group.type == NodeType.group && group.id != kept {
            let left = group.blocks.filter { Self.ownName($0) != id }
            if left.count == group.blocks.count { continue }
            group.blocks = left
            try save(group)
        }
    }

    /// Removes a group and keeps what was filed in it: its lists go back to the top level, nothing
    /// inside them is deleted — `NodeRepository.deleteGroup`.
    public func deleteGroup(_ id: String) throws {
        try guardWritable()
        guard store.readPage(id)?.type == NodeType.group else { return }
        for child in store.ownPages() where child.parent == id {
            let name = groupedName(of: child.id, in: id)
            try editPage(child.id, change: .structural) { var p = $0
                p.parent = nil
                if let name, !WorkspaceStore.canBelongToALine(p) { p.title = name }
                return p
            }
        }
        try deletePage(id)
    }
}
