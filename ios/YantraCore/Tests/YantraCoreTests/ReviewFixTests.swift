import XCTest
@testable import YantraCore

/// Faults a review of the branch found, each pinned as it was reproduced.
class ReviewFixCase: XCTestCase {
    private var roots: [URL] = []

    override func tearDown() {
        for r in roots { try? FileManager.default.removeItem(at: r) }
        roots = []
    }

    /// A workspace in a directory of its own, so that two of them have two lock files.
    func store(_ id: String = "") -> WorkspaceStore {
        let box = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        roots.append(box)
        let s = WorkspaceStore(root: box.appendingPathComponent("ws"), id: id)
        s.scaffold(name: "test", now: 1_787_000_000_000)
        return s
    }
    func writer(_ s: WorkspaceStore) -> WorkspaceWriter { WorkspaceWriter(store: s, device: "test") }
    func list(_ w: WorkspaceWriter, _ title: String = "List") throws -> String { try w.createTopLevel(type: NodeType.list, title: title) }
    func task(_ w: WorkspaceWriter, _ page: String, _ title: String, indent: Int = 0) throws -> String {
        try w.addBlock(to: page, type: NodeType.task, text: title, indent: indent)
    }
    func words(_ s: WorkspaceStore, _ page: String) -> [String] { (s.readPage(page)?.blocks ?? []).map { $0.text ?? "·" } }
    func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }
    func files(_ s: WorkspaceStore) -> [String] {
        ((try? FileManager.default.contentsOfDirectory(atPath: s.pagesDir.path)) ?? []).sorted()
    }

    /// Runs `body` on another thread and waits a moment for it. A write that has to wait for a lock
    /// is still waiting when this returns; the group says when it has finished.
    @discardableResult
    func elsewhere(_ body: @escaping () -> Void) -> DispatchGroup {
        let group = DispatchGroup()
        group.enter()
        Thread.detachNewThread { body(); group.leave() }
        _ = group.wait(timeout: .now() + 0.4)
        return group
    }
}

/// M7: an id read from a shared file is a file name, and must not be a path.
final class UnsafeIdTests: ReviewFixCase {
    func testAnIdWithAPathInItNeverReachesAFileOutsideTheWorkspace() throws {
        let mine = store(), other = store("other")
        let w = writer(mine)
        let l = try list(w)
        // Another workspace's drawing and page, as an id on a shared page could name them.
        let ink = other.pagesDir.appendingPathComponent("sketch.ink"), page = other.pagesDir.appendingPathComponent("page.md")
        try Data("strokes".utf8).write(to: ink)
        try Data("kept".utf8).write(to: page)
        let up = "../../../\(other.root.deletingLastPathComponent().lastPathComponent)/ws/pages"
        XCTAssertTrue(exists(mine.pagesDir.appendingPathComponent("\(up)/sketch.ink")), "the path the test means to reach")

        try w.editPage(l) { var p = $0; p.blocks = [.ink(id: "\(up)/sketch"), .task(TaskRef(id: "\(up)/page", title: "t"))]; return p }
        try w.removeBlock(pageId: l, index: 0)
        try w.removeBlock(pageId: l, index: 0)
        XCTAssertEqual(try Data(contentsOf: ink), Data("strokes".utf8))
        XCTAssertEqual(try Data(contentsOf: page), Data("kept".utf8))

        mine.writeInk("\(up)/sketch", [])
        mine.deletePage("\(up)/page")
        mine.deleteSmartList("../\(up)/page")
        mine.writeImage("\(up)/new", Data([1]))
        XCTAssertTrue(exists(ink)); XCTAssertTrue(exists(page))
        XCTAssertFalse(exists(other.pagesDir.appendingPathComponent("new.jpg")))
        XCTAssertNil(mine.readPage("\(up)/page"))
    }

    func testAPageWhoseFrontmatterNamesAPathIsWrittenBackWhereItWasRead() throws {
        let mine = store(), w = writer(mine)
        let l = try list(w)
        let text = String(decoding: try Data(contentsOf: mine.pageFile(l)), as: UTF8.self)
        try Data(text.replacingOccurrences(of: l, with: "../stolen").utf8).write(to: mine.pageFile(l))
        _ = try task(w, l, "a")
        XCTAssertEqual(words(mine, l), ["a"])
        XCTAssertFalse(exists(mine.root.appendingPathComponent("stolen.md")))
    }
}

/// H2 and M2: a move reads, copies and removes, and nothing may come in between or be left behind.
final class MoveSafetyTests: ReviewFixCase {
    func testASubtaskAddedWhileAMoveIsUnderWayIsNotDeletedWithIt() throws {
        let from = store(), to = store("shared")
        let source = writer(from), other = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        let parent = try task(source, l, "parent")

        var edit: DispatchGroup?
        try WorkspaceMove.moveLines([parent], to: target, from: source, to: destination, afterCopy: {
            edit = elsewhere {
                try? other.editPage(l) { var p = $0; p.blocks.append(.task(TaskRef(id: "late", title: "late", indent: 1))); return p }
            }
        })
        edit?.wait()
        XCTAssertEqual(words(to, target), ["parent"])
        XCTAssertEqual(words(from, l), ["late"])
    }

    func testALineInsertedAboveWhileAMoveIsUnderWayDoesNotChangeWhichLineGoes() throws {
        let from = store(), to = store("shared")
        let source = writer(from), other = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        try source.editPage(l) { var p = $0; p.blocks = [.bullet("goes")]; return p }

        var edit: DispatchGroup?
        try WorkspaceMove.moveLines(["\(l)~0"], to: target, from: source, to: destination, afterCopy: {
            edit = elsewhere {
                try? other.editPage(l) { var p = $0; p.blocks.insert(.bullet("new"), at: 0); return p }
            }
        })
        edit?.wait()
        XCTAssertEqual(words(to, target), ["goes"])
        XCTAssertEqual(words(from, l), ["new"])
    }

    func testMovingToAListThatHasGoneCopiesNothing() throws {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source)
        let t = try task(source, l, "has notes")
        _ = try source.addBlock(to: t, type: NodeType.paragraph, text: "a note")
        let before = files(to)
        XCTAssertThrowsError(try WorkspaceMove.moveLines([t], to: "no-such-list", from: source, to: destination))
        XCTAssertEqual(files(to), before)
        XCTAssertEqual(words(from, l), ["has notes"])
    }

    func testMovingOutOfAReadOnlyWorkspaceCopiesNothing() throws {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        let t = try task(source, l, "has notes")
        _ = try source.addBlock(to: t, type: NodeType.paragraph, text: "a note")
        from.writeManifest(Manifest(formatVersion: 99, name: "newer", createdAt: 1))
        let before = files(to)
        XCTAssertThrowsError(try WorkspaceMove.moveLines([t], to: target, from: source, to: destination))
        XCTAssertThrowsError(try WorkspaceMove.move(nodeId: t, toList: target, from: source, to: destination))
        XCTAssertEqual(files(to), before)
        XCTAssertEqual(words(to, target), [])
    }

    /// The destination is a line with no page yet, so the move makes one.
    func testMovingOntoATaskThatHasNoPageYet() throws {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source), there = try list(destination, "Theirs")
        let t = try task(source, l, "goes"), holder = try task(destination, there, "holder")
        XCTAssertEqual(try WorkspaceMove.moveLines([t], to: holder, from: source, to: destination), 1)
        XCTAssertEqual(words(to, holder), ["goes"])
        XCTAssertEqual(words(from, l), [])
    }

    /// Within one workspace the line's number was read before the lock was taken.
    func testMovingOneTaskTakesItsOwnLineEvenWhenThePageMovedMeanwhile() throws {
        let s = store(), w = writer(s)
        let l = try list(w), target = try list(w, "Target")
        _ = try task(w, l, "stays")
        let t = try task(w, l, "goes")
        let lock = WorkspaceLock(root: s.root)
        lock.lock()
        let move = elsewhere { try? w.moveTask(t, toList: target) }
        var page = try XCTUnwrap(s.readPage(l))
        page.blocks.insert(.bullet("synced in"), at: 0)
        s.writePage(page)
        lock.unlock()
        move.wait()
        XCTAssertEqual(words(s, target), ["goes"])
        XCTAssertEqual(words(s, l), ["synced in", "stays"])
    }
}

/// M1: a screen's selection names unnamed lines by their number, and a sync changes the numbers.
final class SeveralLinesSeenTests: ReviewFixCase {
    /// What a screen holds of a page: every line, by the id the index gives it.
    private func seen(_ s: WorkspaceStore, _ page: String) -> [String: LineRef] {
        var out: [String: LineRef] = [:]
        for (i, b) in (s.readPage(page)?.blocks ?? []).enumerated() {
            let ref = LineRef(b, at: i)
            out[ref.id.isEmpty ? WorkspaceIndex.blockId(pageId: page, index: i) : ref.id] = ref
        }
        return out
    }
    private func setUpPage(_ blocks: [Block]) throws -> (WorkspaceStore, WorkspaceWriter, String) {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.editPage(l) { var p = $0; p.blocks = blocks; return p }
        return (s, w, l)
    }
    private func syncInsert(_ w: WorkspaceWriter, _ page: String, _ block: Block, at i: Int = 0) throws {
        try w.editPage(page) { var p = $0; p.blocks.insert(block, at: i); return p }
    }

    func testDeleteTakesTheSelectedLineAfterALineWasInsertedAbove() throws {
        let (s, w, l) = try setUpPage([.bullet("a"), .bullet("b"), .bullet("c")])
        let held = seen(s, l)
        try syncInsert(w, l, .bullet("new"))
        XCTAssertEqual(try w.removeLines(["\(l)~1"], seen: held), 1)
        XCTAssertEqual(words(s, l), ["new", "a", "c"])
    }

    func testALineThatHasChangedOrWasNeverDescribedIsLeftAlone() throws {
        let (s, w, l) = try setUpPage([.bullet("a"), .bullet("b")])
        let held = seen(s, l)
        try w.editBlockText(pageId: l, index: 1, text: "b, edited")
        XCTAssertEqual(try w.removeLines(["\(l)~1"], seen: held), 0)
        XCTAssertEqual(try w.removeLines(["\(l)~0"], seen: [:]), 0)
        XCTAssertEqual(words(s, l), ["a", "b, edited"])
    }

    func testTwoLinesSayingTheSameThingAreBothTaken() throws {
        let (s, w, l) = try setUpPage([.bullet("x"), .bullet("same"), .bullet("same"), .bullet("z")])
        let held = seen(s, l)
        try syncInsert(w, l, .bullet("new"))
        XCTAssertEqual(try w.removeLines(["\(l)~1", "\(l)~2"], seen: held), 2)
        XCTAssertEqual(words(s, l), ["new", "x", "z"])
    }

    /// The number the screen used is past the end by now.
    func testALineNumberThatNoLongerExistsIsStillFound() throws {
        let (s, w, l) = try setUpPage([.bullet("a"), .bullet("b")])
        let held = seen(s, l)
        try w.removeBlock(pageId: l, index: 0)
        XCTAssertEqual(try w.removeLines(["\(l)~1"], seen: held), 1)
        XCTAssertEqual(words(s, l), [])
    }

    func testAPictureIsFoundByItsOwnFileNotByBeingAPicture() throws {
        let (s, w, l) = try setUpPage([.image(uri: "one"), .image(uri: "two")])
        s.writeImage("one", Data([1])); s.writeImage("two", Data([2]))
        let held = seen(s, l)
        try w.removeBlock(pageId: l, index: 0)
        try syncInsert(w, l, .image(uri: "three"))
        XCTAssertEqual(try w.removeLines(["\(l)~1"], seen: held), 1)
        XCTAssertEqual(s.readPage(l)?.blocks.compactMap(\.picture), ["three"])
        XCTAssertTrue(exists(s.imageFile("one")) == false && exists(s.imageFile("two")) == false)
    }

    func testMoveAndCopyTakeTheSelectedLine() throws {
        let (s, w, l) = try setUpPage([.bullet("a"), .bullet("b")])
        let target = try list(w, "Target")
        let held = seen(s, l)
        try syncInsert(w, l, .bullet("new"))
        XCTAssertEqual(w.copyLines(["\(l)~1"], seen: held), "- b")
        XCTAssertEqual(try w.moveLines(["\(l)~1"], seen: held, to: target), 1)
        XCTAssertEqual(words(s, target), ["b"])
        XCTAssertEqual(words(s, l), ["new", "a"])
    }

    func testAMoveToAnotherWorkspaceTakesTheSelectedLine() throws {
        let (s, w, l) = try setUpPage([.bullet("a"), .bullet("b")])
        let to = store("shared"), destination = writer(to)
        let target = try list(destination, "Theirs")
        let held = seen(s, l)
        try syncInsert(w, l, .bullet("new"))
        XCTAssertEqual(try WorkspaceMove.moveLines(["\(l)~1"], seen: held, to: target, from: w, to: destination), 1)
        XCTAssertEqual(words(to, target), ["b"])
        XCTAssertEqual(words(s, l), ["new", "a"])
    }

    func testDoneTicksTheSelectedTaskWithNoId() throws {
        let (s, w, l) = try setUpPage([.task(TaskRef(id: "", title: "a")), .task(TaskRef(id: "", title: "b"))])
        let held = seen(s, l)
        try syncInsert(w, l, .task(TaskRef(id: "", title: "new")))
        XCTAssertEqual(try w.completeTasks(["\(l)~1"], seen: held), 1)
        let done = (s.readPage(l)?.blocks ?? []).compactMap { b -> String? in
            if case let .task(t) = b, t.status == .done { return t.title }
            return nil
        }
        XCTAssertEqual(done, ["b"])
    }

    func testARangeMovesWithItsLinesAndIsRefusedWhenAnyOfThemChanged() throws {
        let (s, w, l) = try setUpPage([.bullet("keep"), .bullet("one"), .bullet("two"), .bullet("three")])
        let held = seen(s, l)
        try syncInsert(w, l, .bullet("new"))
        XCTAssertEqual(w.copyTextRange(startId: "\(l)~1", startOffset: 0, endId: "\(l)~3", endOffset: 5, seen: held),
                       "- one\n- two\n- three")
        // Something arrives inside the selection: it was never selected, so nothing is deleted.
        try syncInsert(w, l, .bullet("between"), at: 3)
        XCTAssertFalse(try w.editTextRange(startId: "\(l)~1", startOffset: 0, endId: "\(l)~3", endOffset: 5, seen: held, edit: .delete))
        XCTAssertEqual(words(s, l), ["new", "keep", "one", "between", "two", "three"])
        try w.removeBlock(pageId: l, index: 3)
        XCTAssertTrue(try w.editTextRange(startId: "\(l)~1", startOffset: 0, endId: "\(l)~3", endOffset: 5, seen: held, edit: .delete))
        XCTAssertFalse(words(s, l).contains("two"))
        XCTAssertEqual(words(s, l).prefix(2), ["new", "keep"])
    }
}

/// H1, M3 and L9: the clock across workspaces.
final class SessionHomeTests: ReviewFixCase {
    private let t0: Int64 = 1_787_000_000_000

    private func two() throws -> (mine: WorkspaceWriter, shared: WorkspaceWriter, here: String, there: String) {
        let mine = writer(store()), shared = writer(store("shared"))
        let here = try task(mine, try list(mine), "mine"), there = try task(shared, try list(shared), "theirs")
        return (mine, shared, here, there)
    }

    func testTheSessionThatIsInterruptedIsClosedInItsOwnWorkspace() throws {
        let (mine, shared, here, there) = try two()
        let old = try shared.startSession(id: "s1", nodeId: there, startedAt: t0, plannedSecs: 0, device: "phone")
        // A second clock is started on a Personal task; the first one is closed on the way.
        let home = try XCTUnwrap(SessionHome.writer(of: old.id, nodeId: old.nodeId, among: [mine, shared]))
        let row = FocusLedger.settle(home.closingRow(old, device: "phone"), actualSecs: 600, outcome: FocusOutcome.interrupted, now: t0 + 600_000)
        try home.appendFocus(row.line, month: row.monthKey)
        _ = try mine.startSession(id: "s2", nodeId: here, startedAt: t0 + 600_000, plannedSecs: 0, device: "phone")
        XCTAssertEqual(FocusLedger.read(shared.store).map(\.endedAt), [t0 + 600_000])
        XCTAssertEqual(FocusLedger.read(mine.store).map(\.id), ["s2"])
    }

    func testTheSessionIsFoundByItsOwnLineEvenWhenItsTaskHasMovedAway() throws {
        let (mine, shared, _, there) = try two()
        let old = try shared.startSession(id: "s1", nodeId: there, startedAt: t0, plannedSecs: 0, device: "phone")
        let target = try list(mine, "Target")
        try WorkspaceMove.move(nodeId: there, toList: target, from: shared, to: mine)
        XCTAssertTrue(SessionHome.writer(of: old.id, nodeId: old.nodeId, among: [mine, shared]) === shared)
    }

    func testWithNoLineYetTheTasksWorkspaceHasIt() throws {
        let (mine, shared, _, there) = try two()
        XCTAssertTrue(SessionHome.writer(of: "unwritten", nodeId: there, among: [mine, shared]) === shared)
        XCTAssertNil(SessionHome.writer(of: "unwritten", nodeId: "nobody", among: [mine, shared]))
    }

    /// The task is one this device's index does not have, so routing by task would miss the log.
    func testStopItHereWritesWhereTheSessionIs() throws {
        let (mine, shared, _, _) = try two()
        let s = try shared.startSession(id: "s1", nodeId: "not-indexed", startedAt: t0, plannedSecs: 0, device: "tablet")
        XCTAssertTrue(SessionHome.stopElsewhere(s, among: [mine, shared], now: t0 + 600_000))
        XCTAssertEqual(FocusLedger.read(shared.store).first?.endedAt != nil, true)
        XCTAssertEqual(FocusLedger.read(mine.store), [])
    }

    func testStopItHereSaysSoWhenItCannotWrite() throws {
        let (mine, shared, _, there) = try two()
        let s = try shared.startSession(id: "s1", nodeId: there, startedAt: t0, plannedSecs: 0, device: "tablet")
        shared.store.writeManifest(Manifest(formatVersion: 99, name: "newer", createdAt: 1))
        XCTAssertFalse(SessionHome.stopElsewhere(s, among: [mine, shared], now: t0 + 600_000))
        var gone = s
        gone.id = "no-such-session"
        XCTAssertFalse(SessionHome.stopElsewhere(gone, among: [mine, shared], now: t0 + 600_000))
    }

    func testARefusedStartIsOnlyAskedAboutForAFewMinutes() {
        let asked = RefusedStart(nodeId: "n", title: "t", plannedSecs: 0, askedAt: t0)
        XCTAssertTrue(asked.isFresh(now: t0 + 60_000))
        XCTAssertFalse(asked.isFresh(now: t0 + 6 * 60_000))
        XCTAssertFalse(asked.isFresh(now: t0 + 24 * 3_600_000))
    }
}

/// M6: `on:` and `by:` at the end of a title are words somebody typed, unless they plainly are not.
final class TypedOnByTests: ReviewFixCase {
    private func read(_ line: String) throws -> TaskRef {
        guard case let .task(t) = PageCodec.decodeBlock(line) else { throw XCTSkip("not a task: \(line)") }
        return t
    }
    private func written(_ t: TaskRef) -> String { PageCodec.encodeBlock(.task(t)) }

    func testAnOpenOrFinishedLineKeepsATrailingOn() throws {
        for line in ["- [ ] Meeting on:friday ^t1", "- [x] Meeting on:friday ^t1 done:2026-12-01"] {
            XCTAssertEqual(try read(line).title, "Meeting on:friday", line)
        }
    }

    func testWhatIsNotALoginStaysInTheTitle() throws {
        XCTAssertEqual(try read("- [ ] Due by:12/04 ^t1").title, "Due by:12/04")
        XCTAssertEqual(try read("- [~] Lights on:/off ^t1").title, "Lights on:/off")
    }

    func testTheLineAlreadySaysWhoAddedItSoTheWordIsAWord() throws {
        let t = try read("- [ ] Review by:friday ^t1 by:alice")
        XCTAssertEqual(t.title, "Review by:friday")
        XCTAssertEqual(t.author, "alice")
    }

    func testTokensAnOlderBuildStrandedAreStillTakenBack() throws {
        let t = try read("- [~] look into e-tenders on:batunii by:batunii ^abc")
        XCTAssertEqual(t.title, "look into e-tenders")
        XCTAssertEqual(t.startedBy, ["batunii"])
        XCTAssertEqual(t.author, "batunii")
    }

    /// Android takes these off any line with an id, so what is written must not look like one.
    func testWhatIsWrittenKeepsTheWordsInBothApps() throws {
        let s = store(), w = writer(s)
        w.author = { "alice" }
        let l = try list(w)
        for title in ["Meeting on:friday", "Review by:friday", "Stand on:one by:two"] {
            let id = try task(w, l, title)
            try w.setDone(id, true)
            guard case let .task(t)? = s.readPage(l)?.blocks.last else { return XCTFail("no task") }
            XCTAssertEqual(t.title, title.replacingOccurrences(of: ":", with: ": "))
            XCTAssertEqual(t.author, "alice")
            XCTAssertEqual(t.startedBy, [])
        }
        XCTAssertEqual(written(TaskRef(id: "", title: "by:friday")), "- [ ] by: friday")
        // Alone on a named line it is safe as typed, and in the middle it always was.
        XCTAssertEqual(written(TaskRef(id: "t", title: "by:friday")), "- [ ] by:friday ^t")
        XCTAssertEqual(written(TaskRef(id: "t", title: "on:call rota")), "- [ ] on:call rota ^t")
    }
}

/// M8, L1, L3.
final class SmallerWriteTests: ReviewFixCase {
    func testUpkeepWaitsForTheWorkspaceLock() throws {
        let s = store()
        s.writeLabels([LabelDef(id: ":label:bug", name: "Bug"), LabelDef(id: ":label:bug", name: "bug")])
        let lock = WorkspaceLock(root: s.root)
        lock.lock()
        let upkeep = elsewhere { s.upkeep() }
        XCTAssertEqual(s.readLabels().count, 2, "written while somebody else held the lock")
        // What the holder was doing: a sync swapping in another device's labels.
        s.writeLabels(s.readLabels() + [LabelDef(id: ":label:new", name: "new")])
        lock.unlock()
        upkeep.wait()
        XCTAssertEqual(s.readLabels().map(\.name).sorted(), ["Bug", "new"])
    }

    func testAConversionThatIsRefusedKeepsTheTasksPage() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        let t = try task(w, l, "a")
        s.writePage(PageDoc(id: t, type: NodeType.task, parent: l, title: nil, modifiedAt: Date(), device: nil, blocks: []))
        let lock = WorkspaceLock(root: s.root)
        lock.lock()
        var converted: String?
        let convert = elsewhere { converted = try? w.convertBlock(pageId: l, index: 0, to: NodeType.bullet) }
        var page = try XCTUnwrap(s.readPage(l))
        page.blocks.insert(.prose("synced in"), at: 0)
        s.writePage(page)
        lock.unlock()
        convert.wait()
        XCTAssertNil(converted)
        XCTAssertTrue(exists(s.pageFile(t)))
    }

    func testAConvertedTaskTakesItsPageAndSittingsAsADeletedOneDoes() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        let t = try task(w, l, "a")
        _ = try w.addEvent(to: l, title: "", time: EventTime(start: LocalDateTime("2026-12-28T09:00")!, end: LocalDateTime("2026-12-28T10:00")!), forTaskId: t)
        s.writePage(PageDoc(id: t, type: NodeType.task, parent: l, title: nil, modifiedAt: Date(), device: nil, blocks: []))
        XCTAssertNotNil(try w.convertBlock(pageId: l, index: 0, to: NodeType.bullet))
        XCTAssertFalse(exists(s.pageFile(t)))
        XCTAssertEqual(s.readPage(l)?.blocks.map(\.nodeType), [NodeType.bullet])
    }

    func testAnOpenFirstOrLastLineThatHasGoneIsStillKept() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.editPage(l) { var p = $0; p.blocks = [.bullet("other")]; return p }
        XCTAssertFalse(try w.commitLine(pageId: l, line: LineRef(.bullet("first"), at: 0), text: "first, edited"))
        XCTAssertEqual(words(s, l), ["first, edited", "other"])
        XCTAssertFalse(try w.commitLine(pageId: l, line: LineRef(.bullet("last"), at: 40), text: "last, edited"))
        XCTAssertEqual(words(s, l), ["first, edited", "other", "last, edited"])
    }

    func testAMoveOfABlockPastEitherEndStopsAtTheEnd() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.editPage(l) { var p = $0; p.blocks = [.bullet("a"), .bullet("b"), .bullet("c")]; return p }
        try w.moveBlock(pageId: l, from: 0, to: 99)
        XCTAssertEqual(words(s, l), ["b", "c", "a"])
        try w.moveBlock(pageId: l, from: 2, to: -5)
        XCTAssertEqual(words(s, l), ["a", "b", "c"])
    }
}

/// L5: a line written under a day is created with that day, not given it by a second write.
final class LineDueTests: ReviewFixCase {
    private let day = LocalDate("2026-12-28")!

    func testTheDayIsOnTheLineFromTheFirstWrite() throws {
        let read = CaptureParse.parse("ring the bank", lists: [])
        XCTAssertEqual(WeekModel.lineDue(read, day: day), DueSpec(.allDay(day)))
        XCTAssertNil(WeekModel.lineDue(read, day: nil))
    }

    func testATypedDateWinsAndATypedTimeIsKeptOnTheDay() throws {
        let dated = CaptureParse.parse("ring the bank tomorrow", lists: [])
        XCTAssertEqual(WeekModel.lineDue(dated, day: day), dated.due())
        let timed = CaptureParse.parse("ring the bank at 6pm", lists: [])
        let due = try XCTUnwrap(WeekModel.lineDue(timed, day: day))
        XCTAssertEqual(due.value, WeekModel.dueOnDay(timed, current: timed.due(), day: day)?.value)
        XCTAssertEqual(due.reminders, timed.due()?.reminders)
    }
}
