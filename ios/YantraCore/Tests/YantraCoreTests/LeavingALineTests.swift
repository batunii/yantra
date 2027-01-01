import XCTest
@testable import YantraCore

/// Leaving the line you are writing: what it says is read the way capture reads a line
/// (`NodeRepository.readWrittenLine`), and a save that is refused loses nothing.
final class LeavingALineTests: XCTestCase {

    private var dir: URL!
    private var store: WorkspaceStore!
    private var writer: WorkspaceWriter!
    private var page = ""
    /// A Friday.
    private let today = LocalDate("2027-01-01")!

    override func setUpWithError() throws {
        dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("leaving-\(UUID())")
        store = WorkspaceStore(root: dir)
        store.scaffold(name: "T", now: 0)
        writer = WorkspaceWriter(store: store, device: "d")
        page = try writer.createTopLevel(type: NodeType.list, title: "L")
    }
    override func tearDown() { try? FileManager.default.removeItem(at: dir) }

    private var blocks: [Block] { store.readPage(page)?.blocks ?? [] }
    private var index: WorkspaceIndex { WorkspaceIndex.read(store) }
    private func task(_ i: Int) -> TaskRef? { if case let .task(t)? = blocks.indices.contains(i) ? blocks[i] : nil { return t }; return nil }
    /// A new task line, open, as the Task key makes one.
    private func newTask(_ text: String = "") throws -> LineRef {
        _ = try writer.addBlock(to: page, type: NodeType.task, text: text)
        return LineRef(blocks[blocks.count - 1], at: blocks.count - 1)
    }
    private func leave(_ line: LineRef, _ text: String, typed: String? = nil, people: [String] = []) throws -> WorkspaceWriter.Closed {
        let known = index
        let reading = known.reading(text, typed: typed, people: people, today: today)
        return try writer.closeLine(pageId: page, line: line, text: text, reading: reading, known: known)
    }
    /// The pages cannot be written while `body` runs.
    private func refusing(_ body: () throws -> Void) throws {
        let pages = store.pagesDir.path
        try FileManager.default.setAttributes([.posixPermissions: 0o555], ofItemAtPath: pages)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: pages) }
        try body()
    }

    // MARK: readWrittenLine

    /// "call mom friday 6pm" becomes "call mom", due Friday at six.
    func testALineJustWrittenIsReadAsCaptureReadsOne() throws {
        let line = try newTask()
        XCTAssertEqual(try leave(line, "call mom friday 6pm"), .saved(at: 0))
        XCTAssertEqual(task(0)?.title, "call mom")
        let read = CaptureParse.parse("call mom friday 6pm", today: today)
        XCTAssertEqual(read.date, LocalDate("2027-01-08"))
        XCTAssertEqual(read.time, Captured.Time(hour: 18, minute: 0))
        XCTAssertEqual(task(0)?.due, read.due())
        // A typed time is the promise the Due sheet makes: a reminder at the time.
        XCTAssertEqual(task(0)?.due?.reminders, [0])
    }

    func testPriorityPersonAndLabelsAreReadInOneSave() throws {
        let line = try newTask()
        var changes = 0
        writer.onChange = { if $0 == .edit { changes += 1 } }
        _ = try leave(line, "ring the plumber !high @SAI tomorrow #home", people: ["sai"])
        let t = task(0)
        XCTAssertEqual(t?.title, "ring the plumber")
        XCTAssertEqual(t?.priority, "High")
        XCTAssertEqual(t?.assignee, "sai")
        XCTAssertEqual(t?.due, DueSpec(.allDay(LocalDate("2027-01-02")!)))
        XCTAssertEqual(t?.labels, ["home"])
        // The line once, and the label's colour.
        XCTAssertEqual(changes, 2)
        XCTAssertEqual(store.readLabels().map(\.name), ["home"])
    }

    /// What is on the line already stays, and a tag it has is not put on twice.
    func testWhatTheLineHadAlreadyStays() throws {
        let line = try newTask()
        try writer.attachLabel(line.id, "pets", known: index)
        try writer.setPriority(line.id, "Low")
        _ = try leave(line, "feed the cat #Pets #home today")
        XCTAssertEqual(task(0)?.labels, ["pets", "home"])
        XCTAssertEqual(task(0)?.priority, "Low")
        XCTAssertEqual(task(0)?.due, DueSpec(.allDay(today)))
    }

    /// A name that is nobody here, and a line that is only a date, are words.
    func testWhatMeansNothingStaysInTheTitle() throws {
        for text in ["email me @ 5", "ask @nobody", "friday", "buy milk", "!high"] {
            XCTAssertNil(index.reading(text, people: ["sai"], today: today), text)
        }
        let line = try newTask()
        _ = try leave(line, "friday")
        XCTAssertEqual(task(0)?.title, "friday")
        XCTAssertNil(task(0)?.due)
    }

    /// A title that already existed is somebody's words: with nothing read, only the words are saved.
    func testALineThatWasThereAlreadyKeepsItsTime() throws {
        let line = try newTask("Meeting at 6pm")
        _ = try writer.closeLine(pageId: page, line: line, text: "Meetings at 6pm")
        XCTAssertEqual(task(0)?.title, "Meetings at 6pm")
        XCTAssertNil(task(0)?.due)
    }

    /// The rest of a line carried down by Return is read when it is left, with nothing typed on it.
    func testWordsCarriedToANewLineAreRead() throws {
        let line = try newTask("water plants tomorrow")
        _ = try leave(line, "water plants tomorrow")
        XCTAssertEqual(task(0)?.title, "water plants")
        XCTAssertEqual(task(0)?.due, DueSpec(.allDay(LocalDate("2027-01-02")!)))
    }

    /// Changed elsewhere, with nothing typed here: neither the words nor what they said is put over it.
    func testATitleChangedElsewhereIsNotReadOver() throws {
        let line = try newTask("water plants tomorrow")
        try writer.setTitle(line.id, "water the roses")
        _ = try leave(line, "water plants tomorrow")
        XCTAssertEqual(task(0)?.title, "water the roses")
        XCTAssertNil(task(0)?.due)
    }

    /// Gone meanwhile: the note holds all of what was typed, since a note has no date to be given.
    func testALineThatHasGoneIsKeptWithAllItsWords() throws {
        let line = try newTask()
        try writer.removeBlock(pageId: page, index: 0)
        XCTAssertEqual(try leave(line, "call mom friday"), .kept(at: 0))
        XCTAssertEqual(blocks.map { "\($0.nodeType):\($0.text ?? "")" }, ["paragraph:call mom friday"])
    }

    func testALinkIsMadeOfAKnownName() throws {
        let bob = try writer.addBlock(to: page, type: NodeType.task, text: "Call Bob")
        let line = try newTask()
        _ = try leave(line, "[[Call Bob]] before friday")
        XCTAssertEqual(task(1)?.title, "\(Links.encode(label: "Call Bob", targetId: bob)) before")
        XCTAssertEqual(task(1)?.due, DueSpec(.allDay(LocalDate("2027-01-08")!)))
    }

    // MARK: what was pasted

    private func typing(_ steps: [(String, pasted: Bool)]) -> (ClosedLabelWords, String) {
        var w = ClosedLabelWords(), text = ""
        for (i, step) in steps.enumerated() {
            w.edited(from: text, to: step.0, at: Double(i) * 5, pasted: step.pasted)
            w.handled(at: Double(i) * 5)
            text = step.0
        }
        return (w, text)
    }
    private func read(_ steps: [(String, pasted: Bool)]) -> Captured? {
        let (w, text) = typing(steps)
        return index.reading(text, typed: w.typedPart(of: text, caret: text.utf16.count), people: ["sai"], today: today)
    }

    func testNothingPastedIsRead() {
        XCTAssertNil(read([("Meeting friday 6pm !high @sai #home", pasted: true)]))
        // Typed letters beside pasted ones do not make a word of both.
        XCTAssertNil(read([("call fri", pasted: true), ("call friday", pasted: false)]))
        XCTAssertNil(read([("call ", pasted: false), ("call #home", pasted: true)]))
    }

    func testWhatIsTypedRoundAPasteIsRead() {
        // Before, after and in the middle of it.
        let after = read([("Meet friday at Joe's 🍕", pasted: true), ("Meet friday at Joe's 🍕 tomorrow", pasted: false)])
        XCTAssertEqual(after?.title, "Meet friday at Joe's 🍕")
        XCTAssertEqual(after?.date, LocalDate("2027-01-02"))
        let before = read([("!high ", pasted: false), ("!high the !low road", pasted: true)])
        XCTAssertEqual(before?.title, "the !low road")
        XCTAssertEqual(before?.priority, "High")
        let inside = read([("see friday  notes", pasted: true), ("see friday tomorrow notes", pasted: false)])
        XCTAssertEqual(inside?.title, "see friday notes")
        XCTAssertEqual(inside?.date, LocalDate("2027-01-02"))
    }

    func testAPasteThatIsDeletedIsForgotten() {
        let r = read([("friday", pasted: true), ("", pasted: false), ("call mom friday", pasted: false)])
        XCTAssertEqual(r?.title, "call mom")
    }

    /// `~` takes the rest of a line, and may not take what was pasted with it.
    func testAPasteIsNeverTakenOutOfTheLine() {
        XCTAssertNil(read([("buy ~m", pasted: false), ("buy ~milk and eggs", pasted: true), ("buy ~milk and eggs today", pasted: false)]))
        let r = read([("buy ~", pasted: false), ("buy ~milk and eggs", pasted: true), ("buy ~milk and eggs !high", pasted: false)])
        XCTAssertEqual(r?.title, "buy ~milk and eggs")
        XCTAssertEqual(r?.priority, "High")
    }

    /// A paste within a second of typing used to be taken for typing.
    func testAPasteStraightAfterTypingIsNotABurst() {
        var w = ClosedLabelWords()
        w.edited(from: "", to: "a", at: 1); w.handled(at: 1)
        w.edited(from: "a", to: "a #home b", at: 1.1, pasted: true)
        XCTAssertFalse(w.inBurst)
        w.handled(at: 1.1)
        w.edited(from: "a #home b", to: "a #home b c", at: 1.2)
        XCTAssertTrue(w.inBurst)
    }

    /// Finished tags and the marker still leave the line, and the places of the paste move with them.
    func testAPasteKeepsItsPlaceAsFinishedWordsLeave() {
        var w = ClosedLabelWords()
        w.edited(from: "", to: "#pets ", at: 0); w.closed("pets", near: 0); w.handled(at: 0)
        w.edited(from: "#pets ", to: "#pets friday", at: 5, pasted: true); w.handled(at: 5)
        w.edited(from: "#pets friday", to: "#pets friday tomorrow", at: 9)
        let text = "#pets friday tomorrow"
        XCTAssertEqual(w.taken(from: text, caret: 0).text, "friday tomorrow")
        let r = index.reading("friday tomorrow", typed: w.typedPart(of: text, caret: 0), people: [], today: today)
        XCTAssertEqual(r?.title, "friday")
        XCTAssertEqual(r?.date, LocalDate("2027-01-02"))
    }

    /// A tag pasted and then finished by a typed space is a label already, and leaves all the same.
    func testAPastedTagFinishedByASpaceStillLeaves() {
        var w = ClosedLabelWords()
        w.edited(from: "", to: "cat #pets", at: 0, pasted: true); w.handled(at: 0)
        w.edited(from: "cat #pets", to: "cat #pets ", at: 5); w.closed("pets", near: 4)
        XCTAssertEqual(w.typedPart(of: "cat #pets ", caret: 10).utf16.count, w.taken(from: "cat #pets ", caret: 10).text.utf16.count)
    }

    /// Return in the middle: each half knows what of it was pasted.
    func testReturnCarriesThePasteToTheNewLine() {
        var w = ClosedLabelWords()
        w.edited(from: "", to: "go friday see monday", at: 0, pasted: true); w.handled(at: 0)
        w.edited(from: "go friday see monday", to: "go friday\n see monday", at: 5)
        let parts = w.returned("go friday\n see monday", at: 9)
        XCTAssertNil(index.reading(parts.before, typed: w.typedPart(of: parts.before, caret: 0), people: [], today: today))
        let below = w.pastedBelow
        w.reset(holding: parts.after ?? "", pasted: below)
        let next = (parts.after ?? "") + " tomorrow"
        w.edited(from: parts.after ?? "", to: next, at: 9)
        let r = index.reading(next, typed: w.typedPart(of: next, caret: 0), people: [], today: today)
        XCTAssertEqual(r?.title, "see monday")
        XCTAssertEqual(r?.date, LocalDate("2027-01-02"))
    }

    // MARK: a save that is refused

    /// The line is as it was, and the same save goes through once it can.
    func testARefusedSaveChangesNothingAndCanBeMadeAgain() throws {
        let line = try newTask()
        let was = blocks
        try refusing { XCTAssertThrowsError(try self.leave(line, "call mom friday #home")) }
        XCTAssertEqual(blocks, was)
        XCTAssertEqual(try leave(line, "call mom friday #home"), .saved(at: 0))
        XCTAssertEqual(task(0)?.title, "call mom")
    }

    /// Nothing typed is nothing to write, so a page that takes no writes still lets go of the line.
    func testALineLeftAsItWasNeedsNoWrite() throws {
        let line = try newTask("as it was")
        var m = store.readManifest()!
        m.formatVersion = 999
        try store.saveManifest(m)
        XCTAssertTrue(store.isReadOnly)
        XCTAssertEqual(try writer.closeLine(pageId: page, line: line, text: "as it was"), .saved(at: 0))
        XCTAssertThrowsError(try writer.closeLine(pageId: page, line: line, text: "changed"))
    }

    /// Leaving the app: the words are saved and the line stays open, with its dates still to be read.
    func testAnOpenLineIsSavedWhereItIs() throws {
        let note = try writer.addBlock(to: page, type: NodeType.paragraph, text: "")
        XCTAssertFalse(note.isEmpty)
        let open = LineRef(blocks[0], at: 0)
        // The file drops the space at the end, and the line is still found by what it says.
        let now = try XCTUnwrap(try writer.saveOpenLine(pageId: page, line: open, text: "milk and "))
        XCTAssertNotNil(now.find(in: blocks))
        XCTAssertEqual(try writer.closeLine(pageId: page, line: now, text: "milk and eggs"), .saved(at: 0))
        XCTAssertEqual(blocks.map(\.text), ["milk and eggs"])

        let line = try newTask()
        let held = try XCTUnwrap(try writer.saveOpenLine(pageId: page, line: line, text: "call mom friday"))
        XCTAssertEqual(task(1)?.title, "call mom friday")
        _ = try leave(held, "call mom friday")
        XCTAssertEqual(task(1)?.title, "call mom")
        try writer.removeBlock(pageId: page, index: 1)
        XCTAssertNil(try writer.saveOpenLine(pageId: page, line: held, text: "call mum"))
    }

    // MARK: words kept for the next time

    func testUnsavedWordsAreKeptEachOnTheirOwn() throws {
        var kept = UnsavedLines()
        let line = LineRef(.prose("old"), at: 2), other = LineRef(.prose("else"), at: 3)
        let a = try XCTUnwrap(kept.keep("new words", of: line, on: "a"))
        let b = try XCTUnwrap(kept.keep("other", of: line, on: "b"))
        XCTAssertEqual(kept.keep("newer words", of: line, on: "a", as: a), a)
        // Another line of the same page is another entry.
        let second = try XCTUnwrap(kept.keep("second", of: other, on: "a"))
        XCTAssertNotEqual(second, a)
        let back = UnsavedLines(try XCTUnwrap(kept.data))
        XCTAssertEqual(back, kept)
        XCTAssertEqual(back.lines(on: "a").map(\.words), ["newer words", "second"])
        XCTAssertEqual(back.lines(on: "a").map(\.line), [line, other])
        XCTAssertEqual(back.lines(on: "b").map(\.words), ["other"])
        // Cleared, or put back as they were, they are given up: those, and no others.
        XCTAssertNil(kept.keep("  ", of: line, on: "a", as: a))
        XCTAssertEqual(kept.lines(on: "a").map(\.words), ["second"])
        XCTAssertNil(kept.keep("old", of: line, on: "b", as: b))
        XCTAssertEqual(kept.lines(on: "b"), [])
        // A line with nothing to keep gives up nobody else's.
        XCTAssertNil(kept.keep("", of: line, on: "a"))
        XCTAssertEqual(kept.lines(on: "a").map(\.words), ["second"])
        XCTAssertEqual(UnsavedLines(nil), UnsavedLines())
        XCTAssertEqual(UnsavedLines(Data("?".utf8)), UnsavedLines())
    }

    /// Two blank lines of one page look the same. Saving one is not saving the other.
    func testOnlyTheWordsThatWereSavedAreForgotten() throws {
        var kept = UnsavedLines()
        let blank = LineRef(.prose(""), at: 1)
        let a = try XCTUnwrap(kept.keep("first", of: blank, on: page))
        let b = try XCTUnwrap(kept.keep("second", of: LineRef(.prose(""), at: 4), on: page))
        kept.forget(a)
        XCTAssertEqual(kept.lines(on: page).map(\.id), [b])
        // However many there are, none goes to make room.
        for i in 0..<80 { kept.keep("words \(i)", of: blank, on: "p\(i)") }
        XCTAssertEqual(kept.lines(on: page).map(\.words), ["second"])
        // The page deleted by hand takes its own.
        kept.forgetPage(page)
        XCTAssertEqual(kept.lines(on: page), [])
        XCTAssertEqual(kept.lines.count, 80)
    }

    func testUnsavedWordsGoBackOnTheirLine() throws {
        let line = try newTask("old")
        var kept = UnsavedLines()
        kept.keep("new words", of: line, on: page)
        let mine = try XCTUnwrap(kept.lines(on: page).first)
        XCTAssertEqual(try writer.saveUnsaved(mine), .saved(at: 0))
        XCTAssertEqual(blocks.map(\.text), ["new words"])
        // Twice, as after being closed in between: there is still one of them.
        XCTAssertEqual(try writer.saveUnsaved(mine), .saved(at: 0))
        XCTAssertEqual(blocks.map(\.text), ["new words"])
    }

    /// The line says something newer now, or has gone: both are kept.
    func testUnsavedWordsNeverReplaceNewerOnes() throws {
        let line = try newTask("old")
        _ = try writer.addBlock(to: page, type: NodeType.paragraph, text: "below")
        var kept = UnsavedLines()
        kept.keep("mine", of: line, on: page)
        let mine = try XCTUnwrap(kept.lines(on: page).first)
        try writer.setTitle(line.id, "theirs")
        XCTAssertEqual(try writer.saveUnsaved(mine), .kept(at: 1))
        XCTAssertEqual(blocks.map(\.text), ["theirs", "mine", "below"])

        try writer.editPage(page) { var p = $0; p.blocks = []; return p }
        XCTAssertEqual(try writer.saveUnsaved(mine), .kept(at: 0))
        XCTAssertEqual(blocks.map(\.text), ["mine"])
    }

    /// A page that has gone is not made again, and nothing says its words were saved. A task whose page
    /// has gone while its line stays is still there to be written on.
    func testUnsavedWordsOfAPageThatHasGoneStayUnsaved() throws {
        let list = try writer.createTopLevel(type: NodeType.list, title: "Gone")
        _ = try writer.addBlock(to: list, type: NodeType.paragraph, text: "old")
        var kept = UnsavedLines()
        kept.keep("mine", of: LineRef(.prose("old"), at: 0), on: list)
        try writer.deletePage(list)
        XCTAssertEqual(try writer.saveUnsaved(try XCTUnwrap(kept.lines(on: list).first)), .gone)
        XCTAssertFalse(FileManager.default.fileExists(atPath: store.pageFile(list).path))

        let task = try newTask("a task")
        kept.keep("note", of: LineRef(.prose(""), at: 0), on: task.id)
        XCTAssertEqual(try writer.saveUnsaved(try XCTUnwrap(kept.lines(on: task.id).first)), .kept(at: 0))
        XCTAssertEqual(store.readPage(task.id)?.blocks.map(\.text), ["note"])
    }

    // MARK: which lines are new

    func testTheLinesWrittenInThisSitting() {
        let task = LineRef(.task(TaskRef(id: "t", title: "")), at: 0)
        var w = WrittenLines()
        w.made(LineRef(.prose(""), at: 0))
        XCTAssertFalse(w.holds(LineRef(.prose(""), at: 0)))
        w.made(task)
        XCTAssertTrue(w.holds(task))
        w.left(task)
        XCTAssertFalse(w.holds(task))
        // By its key or by its marker: a blank line made a task is being written now.
        w.became(task, saying: "  ")
        XCTAssertTrue(w.holds(task))
        w.left(task)
        w.became(task, saying: "call mom friday")
        XCTAssertFalse(w.holds(task), "words that were a note's are read")
    }

    /// Return in the middle of a title that was there already: what it moves down is still somebody's
    /// words, and what is typed on the new line is not.
    func testWordsMovedDownFromAnOldLineAreNotRead() {
        for (written, title) in [(true, "at with Bo"), (false, nil)] as [(Bool, String?)] {
            var w = ClosedLabelWords()
            w.reset(holding: "Plan at 6pm with Bo")
            w.edited(from: "Plan at 6pm with Bo", to: "Plan \nat 6pm with Bo", at: 5)
            let parts = w.returned("Plan \nat 6pm with Bo", at: 5, written: written)
            let after = parts.after ?? "", below = w.pastedBelow
            w.reset(holding: after, pasted: below)
            XCTAssertEqual(index.reading(after, typed: w.typedPart(of: after, caret: 0), people: [], today: today)?.title, title)
            let next = "tomorrow " + after
            w.edited(from: after, to: next, at: 9)
            let r = index.reading(next, typed: w.typedPart(of: next, caret: 0), people: [], today: today)
            XCTAssertEqual(r?.date, LocalDate("2027-01-02"))
            XCTAssertEqual(r?.title, written ? "at with Bo" : "at 6pm with Bo")
        }
        // Keys that came with the Return are typing.
        var w = ClosedLabelWords()
        let all = "Plan \ntoday at 6pm"
        let parts = w.returned(all, at: 5, typed: 6, written: false)
        XCTAssertEqual(parts.after, "today at 6pm")
        XCTAssertEqual(w.pastedBelow, [6..<12])
    }

    /// The line that opens is the one the file has, not the one the screen was drawn from.
    func testALineOpensAsItIsNow() throws {
        let line = try newTask("old title")
        let drawn = blocks[0]
        _ = try writer.addBlock(to: page, type: NodeType.paragraph, text: "a note")
        let note = blocks[1]
        try writer.setTitle(line.id, "new title")
        try writer.editPage(page) { var p = $0; p.blocks.insert(.prose("above"), at: 0); return p }
        let opened = try XCTUnwrap(PageLines.asItIsNow(drawn, at: 0, in: blocks))
        XCTAssertEqual(opened.index, 1)
        XCTAssertEqual(opened.block.text, "new title")
        XCTAssertEqual(PageLines.asItIsNow(note, at: 1, in: blocks)?.index, 2)
        // Gone, or saying something else: there is no such line to open.
        XCTAssertNil(PageLines.asItIsNow(.prose("a note, before"), at: 1, in: blocks))
    }

    // MARK: pictures

    private func pictures() -> [String] {
        let names = (try? FileManager.default.contentsOfDirectory(atPath: store.pagesDir.path)) ?? []
        return names.filter { $0.hasSuffix(".jpg") }.sorted()
    }
    private let bytes = Data([0xFF, 0xD8, 1, 2, 3])

    func testAPictureAndItsLineArriveTogether() throws {
        _ = try writer.addBlock(to: page, type: NodeType.paragraph, text: "above")
        _ = try writer.addBlock(to: page, type: NodeType.paragraph, text: "below")
        try writer.addPicture("p1", bytes, to: page, afterIndex: 0)
        XCTAssertEqual(blocks.map(\.nodeType), [NodeType.paragraph, NodeType.image, NodeType.paragraph])
        XCTAssertEqual(try Data(contentsOf: store.imageFile("p1")), bytes)
        XCTAssertEqual(try writer.pastePicture("p2", bytes, on: page, at: 2), 4)
        XCTAssertEqual(pictures(), ["p1.jpg", "p2.jpg"])
    }

    /// No such page, no such line: the picture does not stay behind with nothing naming it.
    func testAPictureWhoseLineIsRefusedLeavesNoFile() throws {
        XCTAssertThrowsError(try writer.addPicture("p1", bytes, to: "nowhere"))
        XCTAssertEqual(pictures(), [])
        XCTAssertThrowsError(try writer.pastePicture("p2", bytes, on: "nowhere", at: 0))
        XCTAssertThrowsError(try writer.pastePicture("p3", bytes, on: page, at: 9))
        XCTAssertEqual(pictures(), [])
        // Another page that cannot be read does not keep it.
        let other = store.pageFile("other")
        try Data([0xFF, 0xFE, 0xFF]).write(to: other)
        try FileManager.default.setAttributes([.posixPermissions: 0], ofItemAtPath: other.path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o644], ofItemAtPath: other.path) }
        XCTAssertThrowsError(try writer.addPicture("p4", bytes, to: "nowhere"))
        XCTAssertEqual(pictures(), [])
    }
}
