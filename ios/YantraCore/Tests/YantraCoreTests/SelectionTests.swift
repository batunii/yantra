import XCTest
@testable import YantraCore

/// A selection over several lines of a page, and several rows of a list: Copy, Delete, Done, the
/// marks and Move. `conformance/pages/selection.json` is what Android's `PageText.kt` and the
/// clipboard rule in `WorkspaceWriter.kt` make of random pages. The writer half is Android's
/// `SelectionBatchTest.kt` and `MoveSeveralAtOnceTest.kt`, expectation for expectation.
final class SelectionTests: XCTestCase {
    struct Case: Decodable {
        let page: String; let fromBlock, fromOffset, toBlock, toOffset: Int
        let copy, deleted, removed, highlighted, underlined: String
        let picked: [Int]; let pickedCopy: String
    }

    private var roots: [URL] = []
    private var changes = 0

    override func tearDown() {
        for r in roots { try? FileManager.default.removeItem(at: r) }
        roots = []
    }

    private func store(_ id: String = "") -> WorkspaceStore {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        roots.append(root)
        let s = WorkspaceStore(root: root, id: id); s.scaffold(name: "test", now: 1_787_000_000_000)
        return s
    }
    private func writer(_ store: WorkspaceStore) -> WorkspaceWriter {
        let w = WorkspaceWriter(store: store, device: "test")
        w.onChange = { [unowned self] _ in changes += 1 }
        return w
    }
    private func list(_ w: WorkspaceWriter, _ title: String) throws -> String { try w.createTopLevel(type: NodeType.list, title: title) }
    private func add(_ w: WorkspaceWriter, _ page: String, _ type: String, _ text: String, indent: Int = 0) throws -> String {
        try w.addBlock(to: page, type: type, text: text, indent: indent)
    }
    private func shape(_ s: WorkspaceStore, _ id: String) -> [String] {
        (s.readPage(id)?.blocks ?? []).map { b in
            let words: String
            switch b {
            case let .task(t): words = t.title
            case let .prose(t, _, _): words = t
            case let .heading(t, _, _): words = "# " + t
            default: words = "·"
            }
            return String(repeating: "  ", count: b.indent) + words
        }
    }
    private func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }

    // MARK: the arithmetic, against Android's

    func testCopyDeleteAndTheMarksAreAndroids() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../../../conformance/pages/selection.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: url))
        XCTAssertEqual(cases.count, 600)
        var wrong: [String] = []
        for (n, c) in cases.enumerated() {
            let blocks = PageCodec.decode(c.page).blocks
            let from = PageText.Point(block: c.fromBlock, offset: c.fromOffset), to = PageText.Point(block: c.toBlock, offset: c.toOffset)
            let deleted = PageText.delete(blocks, from, to)
            let got = [
                PageText.clipboard(PageText.copy(blocks, from, to)),
                PageCodec.encodeLines(BlockRuns.normalized(deleted.blocks)),
                PageCodec.encodeLines(deleted.removed),
                PageCodec.encodeLines(BlockRuns.normalized(PageText.mark(blocks, from, to, .highlight))),
                PageCodec.encodeLines(BlockRuns.normalized(PageText.mark(blocks, from, to, .underline))),
                PageText.clipboard(c.picked.map { blocks[$0] }),
            ]
            let want = [c.copy, c.deleted, c.removed, c.highlighted, c.underlined, c.pickedCopy]
            for (i, name) in ["copy", "delete", "removed", "highlight", "underline", "picked"].enumerated() where !got[i].utf16.elementsEqual(want[i].utf16) {
                wrong.append("case \(n) \(name) \(c.fromBlock):\(c.fromOffset)-\(c.toBlock):\(c.toOffset) on \(c.page.debugDescription): \(got[i].debugDescription) vs \(want[i].debugDescription)")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(2))")
    }

    // MARK: the writes (SelectionBatchTest.kt)

    func testPositionalIdsAreAllResolvedBeforeAnyLineGoes() throws {
        let s = store(), w = writer(s)
        let doc = try list(w, "Doc")
        let ids = try ["p0", "p1", "p2", "p3", "p4"].map { try add(w, doc, NodeType.paragraph, $0) }
        changes = 0
        XCTAssertEqual(try w.removeLines([ids[3], ids[1]]), 2)
        XCTAssertEqual(shape(s, doc), ["p0", "p2", "p4"])
        XCTAssertEqual(changes, 1)
    }

    func testWhatWasIndentedUnderADeletedLineStaysAtALegalDepth() throws {
        let s = store(), w = writer(s)
        let l = try list(w, "List")
        let a = try add(w, l, NodeType.task, "a")
        _ = try add(w, l, NodeType.task, "a1", indent: 1)
        let b = try add(w, l, NodeType.task, "b")
        _ = try add(w, a, NodeType.paragraph, "a note inside a")
        XCTAssertTrue(exists(s.pageFile(a)))
        XCTAssertEqual(try w.removeLines([a, b]), 2)
        XCTAssertEqual(shape(s, l), ["a1"])
        XCTAssertFalse(exists(s.pageFile(a)))
    }

    func testLinesOnTwoPagesAreOneChange() throws {
        let s = store(), w = writer(s)
        let one = try list(w, "One"), two = try list(w, "Two")
        let x = try add(w, one, NodeType.task, "x")
        _ = try add(w, one, NodeType.task, "keep")
        let y = try add(w, two, NodeType.task, "y")
        changes = 0
        XCTAssertEqual(try w.removeLines([x, y, "no-such-id"]), 2)
        XCTAssertEqual(shape(s, one), ["keep"])
        XCTAssertEqual(shape(s, two), [])
        XCTAssertEqual(changes, 1)
        XCTAssertEqual(try w.removeLines(["no-such-id"]), 0)
        XCTAssertEqual(try w.removeLines([]), 0)
        XCTAssertEqual(changes, 1)
    }

    func testASketchAndAPictureTakeTheirFilesAndATaskItsSittings() throws {
        let s = store(), w = writer(s)
        let doc = try list(w, "Doc")
        let ink = try add(w, doc, NodeType.ink, "")
        s.writeInk(ink, [Data([1, 2, 3])])
        s.writeImage("pic", Data([9]))
        let picture = try add(w, doc, NodeType.bullet, ImageEmbed.of("pic"))
        let task = try add(w, doc, NodeType.task, "booked")
        try w.addEvent(to: doc, title: "", time: EventTime(start: LocalDateTime("2026-12-24T09:00")!, end: LocalDateTime("2026-12-24T10:00")!), forTaskId: task)
        _ = try add(w, doc, NodeType.paragraph, "after")
        changes = 0
        XCTAssertEqual(try w.removeLines([ink, picture, task]), 3)
        XCTAssertFalse(exists(s.inkFile(ink)))
        XCTAssertFalse(exists(s.imageFile("pic")))
        // The time set aside for a deleted task goes with it, as `removeBlock` has it on iOS.
        XCTAssertEqual(shape(s, doc), ["after"])
        XCTAssertEqual(changes, 1)
    }

    func testDoneTicksTheOpenTasksAndPassesOverTheRest() throws {
        let s = store(), w = writer(s)
        let l = try list(w, "List")
        let open = try add(w, l, NodeType.task, "open")
        let started = try add(w, l, NodeType.task, "started")
        let finished = try add(w, l, NodeType.task, "finished")
        let note = try add(w, l, NodeType.paragraph, "a note")
        let lastWeek = LocalDate(year: 2026, month: 12, day: 1), today = LocalDate(year: 2026, month: 12, day: 20)
        try w.editTask(started) { var t = $0; t.status = .inProgress; t.startedBy = ["sai"]; return t }
        try w.editTask(finished) { var t = $0; t.status = .done; t.doneAt = lastWeek; return t }
        changes = 0
        XCTAssertEqual(try w.completeTasks([open, started, finished, note], today: today), 2)
        var tasks: [String: TaskRef] = [:]
        for b in s.readPage(l)!.blocks { if case let .task(t) = b { tasks[t.title] = t } }
        XCTAssertEqual(tasks["open"]?.status, .done)
        XCTAssertEqual(tasks["open"]?.doneAt, today)
        XCTAssertEqual(tasks["started"]?.status, .done)
        XCTAssertEqual(tasks["started"]?.startedBy, [])
        XCTAssertEqual(tasks["finished"]?.doneAt, lastWeek)
        XCTAssertEqual(shape(s, l)[3], "a note")
        XCTAssertEqual(changes, 1)
    }

    func testATextDeleteAcrossBlocksIsOneWriteAndTakesACoveredTasksPage() throws {
        let s = store(), w = writer(s)
        let doc = try list(w, "Doc")
        let p0 = try add(w, doc, NodeType.paragraph, "alpha beta")
        let task = try add(w, doc, NodeType.task, "covered")
        _ = try add(w, task, NodeType.paragraph, "inside the task")
        let p2 = try add(w, doc, NodeType.paragraph, "gamma delta")
        _ = try add(w, doc, NodeType.paragraph, "after")
        changes = 0
        XCTAssertTrue(try w.editTextRange(startId: p0, startOffset: 6, endId: p2, endOffset: 6, edit: .delete))
        XCTAssertEqual(shape(s, doc), ["alpha delta", "after"])
        XCTAssertFalse(exists(s.pageFile(task)))
        XCTAssertEqual(changes, 1)
    }

    func testATextHighlightAcrossBlocksAndCopyWithoutIds() throws {
        let s = store(), w = writer(s)
        let doc = try list(w, "Doc")
        let p0 = try add(w, doc, NodeType.paragraph, "one two")
        _ = try add(w, doc, NodeType.task, "a task")
        let p2 = try add(w, doc, NodeType.paragraph, "three four")
        XCTAssertEqual(w.copyTextRange(startId: p0, startOffset: 4, endId: p2, endOffset: 5), "two\n\n- [ ] a task\n\nthree")
        XCTAssertTrue(try w.editTextRange(startId: p0, startOffset: 4, endId: p2, endOffset: 5, edit: .highlight))
        XCTAssertEqual(shape(s, doc), ["one ==two==", "a task", "==three== four"])
        let other = try list(w, "Other")
        let x = try add(w, other, NodeType.paragraph, "x")
        XCTAssertFalse(try w.editTextRange(startId: p0, startOffset: 0, endId: x, endOffset: 1, edit: .delete))
        XCTAssertEqual(w.copyTextRange(startId: p0, startOffset: 0, endId: x, endOffset: 1), "")
    }

    func testCopyIsTheFilesOwnLinesInPageOrderWithoutIdentities() throws {
        let s = store(), w = writer(s)
        let doc = try list(w, "Doc")
        let h = try add(w, doc, NodeType.heading, "Plan")
        let t = try add(w, doc, NodeType.task, "Call Bob")
        let n1 = try add(w, doc, NodeType.numbered, "first")
        let n2 = try add(w, doc, NodeType.numbered, "second")
        let ink = try add(w, doc, NodeType.ink, "")
        try w.setLabels(t, ["phone"])
        changes = 0
        XCTAssertEqual(w.copyLines([n2, ink, t, h, n1]), "# Plan\n\n- [ ] Call Bob #phone\n1. first\n2. second")
        XCTAssertEqual(changes, 0)
    }

    func testCopySetsLinesFlushLeftAndKeepsTheirShapeBelowThat() throws {
        let s = store(), w = writer(s)
        let l = try list(w, "List")
        _ = try add(w, l, NodeType.task, "a")
        let a1 = try add(w, l, NodeType.task, "a1", indent: 1)
        let a2 = try add(w, l, NodeType.task, "a2", indent: 2)
        let lines = w.copyLines([a2, a1]).split(separator: "\n").map { PageCodec.decodeBlock(String($0)) }
        XCTAssertEqual(lines.map(\.text), ["a1", "a2"])
        XCTAssertEqual(lines.map(\.indent), [0, 1])
        for case let .task(t) in lines { XCTAssertEqual(t.id, "") }
    }

    // MARK: moving several (MoveSeveralAtOnceTest.kt)

    /// `a, a1 (under a), a2 (under a), b, c, c1 (under c), d` and an empty list beside it.
    private func fixture(_ w: WorkspaceWriter) throws -> (from: String, to: String, ids: [String: String]) {
        let from = try list(w, "From"), to = try list(w, "To")
        var ids: [String: String] = [:]
        for t in ["a", "a1", "a2", "b", "c", "c1", "d"] {
            ids[t] = try add(w, from, NodeType.task, t, indent: ["a1", "a2", "c1"].contains(t) ? 1 : 0)
        }
        return (from, to, ids)
    }

    func testEachLineTakesWhatIsUnderItAndTheyKeepTheirOrder() throws {
        let s = store(), w = writer(s), f = try fixture(w)
        _ = try add(w, f.to, NodeType.task, "already here")
        changes = 0
        XCTAssertEqual(try w.moveLines([f.ids["c"]!, f.ids["a"]!], to: f.to), 2)
        XCTAssertEqual(shape(s, f.from), ["b", "d"])
        XCTAssertEqual(shape(s, f.to), ["already here", "a", "  a1", "  a2", "c", "  c1"])
        XCTAssertEqual(changes, 1)
    }

    func testASubtaskPickedOnItsOwnArrivesFlushLeftAndOneAlreadyTravellingIsMovedOnce() throws {
        let s = store(), w = writer(s), f = try fixture(w)
        try w.moveLines([f.ids["a2"]!, f.ids["d"]!], to: f.to)
        XCTAssertEqual(shape(s, f.from), ["a", "  a1", "b", "c", "  c1"])
        XCTAssertEqual(shape(s, f.to), ["a2", "d"])
        let other = try list(w, "Other")
        XCTAssertEqual(try w.moveLines([f.ids["a1"]!, f.ids["a"]!], to: other), 2)
        XCTAssertEqual(shape(s, other), ["a", "  a1"])
        XCTAssertEqual(shape(s, f.from), ["b", "c", "  c1"])
    }

    func testATaskWithNotesTakesThemAlongAndTheWorkspaceReadsClean() throws {
        let s = store(), w = writer(s), f = try fixture(w)
        let a = f.ids["a"]!, a1 = f.ids["a1"]!
        _ = try add(w, a, NodeType.paragraph, "a note in a")
        _ = try add(w, a1, NodeType.paragraph, "a note in a1")
        try w.moveLines([a], to: f.to)
        XCTAssertEqual(s.readPage(a)?.parent, f.to)
        XCTAssertEqual(s.readPage(a1)?.parent, f.to)
        let read = WorkspaceIndex.read(s)
        XCTAssertEqual(read.problems, [])
        XCTAssertEqual(read.nodes[a]?.parentId, f.to)
    }

    func testWhatIsAlreadyThereOrCannotGoIsLeftAlone() throws {
        let s = store(), w = writer(s), f = try fixture(w)
        let here = try add(w, f.to, NodeType.task, "here")
        let inside = try add(w, f.ids["b"]!, NodeType.task, "inside b")
        changes = 0
        XCTAssertEqual(try w.moveLines([here, "no-such-id"], to: f.to), 0)
        XCTAssertEqual(try w.moveLines([], to: f.to), 0)
        XCTAssertEqual(changes, 0)
        XCTAssertEqual(try w.moveLines([f.ids["b"]!, f.ids["d"]!], to: inside), 1)
        XCTAssertTrue(shape(s, f.from).contains("b"))
        XCTAssertFalse(shape(s, f.from).contains("d"))
    }

    func testLinesFromTwoPagesArrivePageByPage() throws {
        let s = store(), w = writer(s), f = try fixture(w)
        let other = try list(w, "Other")
        let x = try add(w, other, NodeType.task, "x"), y = try add(w, other, NodeType.task, "y")
        try w.moveLines([y, f.ids["d"]!, x, f.ids["b"]!], to: f.to)
        XCTAssertEqual(shape(s, f.to), ["x", "y", "b", "d"])
    }

    /// Two places where this build keeps lines that Android would lose: a destination with no page
    /// (`appendLines` writes nothing and `strike` still runs), and a destination owned by a line
    /// that travels under a picked one.
    func testALineIsNeverStruckWithoutSomewhereToGo() throws {
        let s = store(), w = writer(s), f = try fixture(w)
        let before = shape(s, f.from)
        changes = 0
        XCTAssertEqual(try w.moveLines([f.ids["a"]!], to: "no-such-page"), 0)
        XCTAssertEqual(try w.moveLines([f.ids["a"]!], to: f.ids["a1"]!), 0)
        XCTAssertEqual(shape(s, f.from), before)
        XCTAssertEqual(changes, 0)
    }

    func testToAnotherWorkspaceTheFilesGoTooAndNothingIsLeftBehind() throws {
        let here = store(""), there = store("93c907a5-4c1a-481f-9016-1a57e44b5ad4")
        let w = writer(here), w2 = writer(there), f = try fixture(w)
        let to = try list(w2, "There")
        let a = f.ids["a"]!, a1 = f.ids["a1"]!
        _ = try add(w, a, NodeType.paragraph, "a note in a")
        _ = try add(w, a1, NodeType.paragraph, "a note in a1")
        let ink = try add(w, a, NodeType.ink, "")
        here.writeInk(ink, [Data([1, 2, 3])])
        let loose = try add(w, f.from, NodeType.ink, "")
        here.writeInk(loose, [Data([4])])
        here.writeImage("pic", Data([9]))
        let picture = try add(w, f.from, NodeType.bullet, ImageEmbed.of("pic"))

        XCTAssertEqual(try WorkspaceMove.moveLines([a, f.ids["d"]!, loose, picture], to: to, from: w, to: w2), 4)

        XCTAssertEqual(shape(here, f.from), ["b", "c", "  c1"])
        XCTAssertEqual(shape(there, to), ["a", "  a1", "  a2", "d", "·", "·"])
        for gone in [here.pageFile(a), here.pageFile(a1), here.inkFile(ink), here.inkFile(loose), here.imageFile("pic")] {
            XCTAssertFalse(exists(gone), gone.lastPathComponent)
        }
        XCTAssertEqual(there.readPage(a)?.parent, to)
        XCTAssertEqual(there.readPage(a1)?.parent, to)
        XCTAssertEqual(there.readInk(ink), [Data([1, 2, 3])])
        XCTAssertEqual(there.readInk(loose), [Data([4])])
        XCTAssertTrue(exists(there.imageFile("pic")))
        XCTAssertEqual(WorkspaceIndex.read(there).problems, [])
        XCTAssertEqual(WorkspaceIndex.read(here).problems, [])
    }
}
