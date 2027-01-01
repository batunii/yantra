import Foundation

// What happens to the line being written when it is left: read for dates, people and priority, saved,
// or kept for later when it cannot be saved.

extension WorkspaceIndex {
    /// What a task line just written on a page says, read the way capture reads a line: "call mom
    /// friday 6pm" is "call mom", due Friday at six. Nil when it says nothing but its words
    /// (`NodeRepository.readWrittenLine`).
    ///
    /// Only ever for a line made in this sitting and only once, when it is left. A title that already
    /// existed is somebody's words, and "Meeting at 6pm" must not lose its time to an edit of its
    /// spelling. No list names are looked up: a line on a page is already where it was written. As on
    /// Android, and as in a view's capture (`viewCapture`), a `~name` still leaves the title.
    ///
    /// `typed` is the same text with what was pasted hidden (`ClosedLabelWords.typedPart`): none of
    /// that is read, and all of it stays in the title.
    public func reading(_ text: String, typed: String? = nil, people: [String], today: LocalDate = .today(),
                        now: Captured.Time? = nil) -> Captured? {
        let text = OneLine.spaces(text)
        let said = OneLine.spaces(typed ?? text)
        let units = Array(text.utf16), shown = Array(said.utf16)
        guard units.count == shown.count else { return nil }
        var parsed = CaptureParse.parse(said, today: today, now: now, people: people, links: linkIds(for: said))
        guard parsed.hasAnything, !KText.isBlank(parsed.title) else { return nil }
        // Put back, in order, what was hidden.
        var hidden: [UInt16] = []
        for (unit, seen) in zip(units, shown) where seen == PastedText.hidden { hidden.append(unit) }
        var title = Array(parsed.title.utf16), next = 0
        for i in title.indices where title[i] == PastedText.hidden {
            guard next < hidden.count else { return nil }
            title[i] = hidden[next]; next += 1
        }
        // A `~` takes the rest of the line, and would have taken some of it.
        guard next == hidden.count else { return nil }
        parsed.title = String(decoding: title, as: UTF16.self)
        return parsed
    }
}

extension Captured {
    /// The task with what was read on it, over what it had; labels are added (`applyCaptured`).
    func put(on task: TaskRef, known: WorkspaceIndex) -> TaskRef {
        var t = task
        t.title = title
        if let due = due() { t.due = due }
        if let priority { t.priority = priority }
        if let assignee { t.assignee = assignee }
        t.labels = known.attaching(labels, to: t.labels)
        return t
    }
}

/// Which characters of a field were pasted, kept right through every edit.
enum PastedText {
    /// Stands for one pasted unit: no pattern of the grammar has it, and it is not a space.
    static let hidden: UInt16 = 0xFFFC

    /// The ranges after the field went from `a` to `b`, with the new part added when that was pasted.
    static func edited(_ ranges: [Range<Int>], from a: [UInt16], to b: [UInt16], pasted: Bool) -> [Range<Int>] {
        guard pasted || !ranges.isEmpty else { return [] }
        let change = TextChange(a, b), moved = b.count - a.count
        let gone = change.head..<(a.count - change.tail)
        var out: [Range<Int>] = []
        for r in ranges {
            // What is left of it on either side of the edit.
            let leftEnd: Int = min(r.upperBound, gone.lowerBound)
            let rightStart: Int = max(r.lowerBound, gone.upperBound)
            if r.lowerBound < leftEnd { out.append(r.lowerBound..<leftEnd) }
            if rightStart < r.upperBound { out.append((rightStart + moved)..<(r.upperBound + moved)) }
        }
        if pasted, change.head < b.count - change.tail { out.append(change.head..<(b.count - change.tail)) }
        return out
    }

    static func without(_ span: Range<Int>, in ranges: [Range<Int>]) -> [Range<Int>] {
        ranges.flatMap { r -> [Range<Int>] in
            guard r.overlaps(span) else { return [r] }
            var out: [Range<Int>] = []
            if r.lowerBound < span.lowerBound { out.append(r.lowerBound..<span.lowerBound) }
            if span.upperBound < r.upperBound { out.append(span.upperBound..<r.upperBound) }
            return out
        }
    }

    /// `text` with each pasted character hidden. Its spaces are left: a word typed after a pasted
    /// space stands on its own.
    static func hiding(_ ranges: [Range<Int>], in text: String) -> String {
        guard !ranges.isEmpty else { return text }
        var units = Array(text.utf16)
        for r in ranges {
            for i in r.clamped(to: 0..<units.count) {
                let space: Bool = Unicode.Scalar(units[i]).map(KText.isWhitespace) ?? false
                if !space { units[i] = hidden }
            }
        }
        return String(decoding: units, as: UTF16.self)
    }

    /// Where `text` has hidden characters.
    static func ranges(in text: String) -> [Range<Int>] {
        var out: [Range<Int>] = []
        for (i, u) in text.utf16.enumerated() where u == hidden {
            if let last = out.last, last.upperBound == i { out[out.count - 1] = last.lowerBound..<(i + 1) } else { out.append(i..<(i + 1)) }
        }
        return out
    }
}

/// The task lines made on a page in this sitting, by id: read when they are left
/// (`NodePageViewModel.written`).
public struct WrittenLines: Equatable, Sendable {
    private var ids: Set<String> = []
    public init() {}

    public func holds(_ line: LineRef) -> Bool { line.type == NodeType.task && ids.contains(line.id) }

    /// A line was made, by its key or by Return.
    public mutating func made(_ line: LineRef) { if line.type == NodeType.task, !line.id.isEmpty { ids.insert(line.id) } }

    /// A line that said `words` was given a kind. Blank and a task now, it is a task being written. On
    /// Android only the Task key counts; here "[] " does too, since it is the same thing to have done.
    public mutating func became(_ line: LineRef, saying words: String) { if KText.isBlank(words) { made(line) } }

    /// It has been left, and read: once is all.
    public mutating func left(_ line: LineRef) { ids.remove(line.id) }
}

/// Words typed on a line that could not be saved before its page was left: kept on this phone, and put
/// back when the page is next opened.
///
/// **They go only once they are saved**, or when somebody gives them up: by clearing the field, or by
/// deleting the line or the page. So each has an id of its own, and saving one line forgets no other.
/// Two blank lines are not to be told apart by what they say.
///
/// Not in the workspace's files. They are what could not be written, and another device has no use for
/// half a line.
public struct UnsavedLines: Codable, Equatable {
    public struct Line: Codable, Equatable, Identifiable {
        public let id: String
        public let pageId: String
        /// The line as it was opened.
        public let line: LineRef
        public let words: String
    }
    public private(set) var lines: [Line] = []

    public init() {}
    /// What `data` gave. Anything else is none.
    public init(_ data: Data?) {
        if let data, let was = try? JSONDecoder().decode(UnsavedLines.self, from: data) { self = was }
    }
    public var data: Data? { try? JSONEncoder().encode(self) }

    /// Oldest first.
    public func lines(on pageId: String) -> [Line] { lines.filter { $0.pageId == pageId } }

    /// Keeps `words`, in place of those kept as `id`. Returns what they are kept as, or nil when there
    /// is nothing to keep: a field that was cleared, or says what the line says already.
    @discardableResult
    public mutating func keep(_ words: String, of line: LineRef, on pageId: String, as id: String? = nil) -> String? {
        let at = lines.firstIndex { $0.id == id }
        guard !KText.isBlank(words), words != line.text else {
            if let at { lines.remove(at: at) }
            return nil
        }
        let kept = Line(id: id ?? UUID().uuidString, pageId: pageId, line: line, words: words)
        if let at { lines[at] = kept } else { lines.append(kept) }
        return kept.id
    }

    /// Saved, or given up.
    public mutating func forget(_ id: String) { lines.removeAll { $0.id == id } }

    /// The page was deleted by hand, and everything on it.
    public mutating func forgetPage(_ pageId: String) { lines.removeAll { $0.pageId == pageId } }
}

extension WorkspaceWriter {
    /// Saves an open line's words and leaves it open, for when the app is being left. Returns the line
    /// as the file has it now, or nil, with nothing written, when it is no longer on the page.
    public func saveOpenLine(pageId: String, line: LineRef, text: String) throws -> LineRef? {
        guard let at = try saveWords(pageId: pageId, line: line, text: text) else { return nil }
        // Nothing was written: it is still the line that was opened, whatever it says by now.
        guard OneLine.spaces(text) != line.text, let blocks = store.readPage(pageId)?.blocks, blocks.indices.contains(at) else {
            var same = line
            same.index = at
            return same
        }
        // From the file, which does not keep the spaces at the end.
        return LineRef(blocks[at], at: at)
    }

    /// Puts words kept by `UnsavedLines` on their page. Back on their line while it says what it said
    /// when it was opened; otherwise as a note of their own, under it or where it was. `.gone`, with
    /// nothing written, when there is no such page and no line whose page it would be.
    public func saveUnsaved(_ kept: UnsavedLines.Line) throws -> Closed {
        let words = OneLine.spaces(kept.words)
        let page = store.readPage(kept.pageId)
        if page == nil, locateLine(kept.pageId) == nil { return .gone }
        let blocks = page?.blocks ?? []
        let at = kept.line.find(in: blocks)
        if let at, blocks[at].text == words { return .saved(at: at) }
        if let at, kept.line.says(blocks[at]) {
            return try closeLine(pageId: kept.pageId, line: kept.line, text: words)
        }
        let above = at ?? kept.line.index - 1
        _ = try addBlock(to: kept.pageId, type: NodeType.paragraph, text: words, afterIndex: above)
        return .kept(at: min(above + 1, blocks.count))
    }

    /// A picture and the line that shows it, under `afterIndex` or last.
    public func addPicture(_ id: String, _ bytes: Data, to pageId: String, afterIndex: Int? = nil) throws {
        try withPicture(id, bytes) {
            _ = try addBlock(to: pageId, type: NodeType.image, text: id, afterIndex: afterIndex)
        }
    }

    /// `pastePicture(_:on:at:)` with the picture itself. Throws when there is no such line.
    public func pastePicture(_ id: String, _ bytes: Data, on pageId: String, at index: Int) throws -> Int {
        try withPicture(id, bytes) {
            guard let next = try pastePicture(id, on: pageId, at: index) else { throw NotHere(what: "line", id: "\(index)") }
            return next
        }
    }

    /// The picture's file first, so a line never names one that is not there, and away again when the
    /// line is refused. `id` is new, so nothing else can name it.
    private func withPicture<T>(_ id: String, _ bytes: Data, _ line: () throws -> T) throws -> T {
        try saveImage(id, bytes)
        do { return try line() } catch {
            locked { try? FileManager.default.removeItem(at: store.imageFile(id)) }
            throw error
        }
    }
}
