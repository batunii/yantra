import XCTest
@testable import YantraCore

/// What a line may take with it. A line's id names a page, and anybody can write an id on a line: one
/// that is on another line too, or that is a list's, is not the line's to delete or to move.
final class OneIdTwoLinesTests: NothingLostCase {
    private func note(_ w: WorkspaceWriter, _ page: String, _ text: String) throws { _ = try w.addBlock(to: page, type: NodeType.paragraph, text: text) }
    private func write(_ s: WorkspaceStore, _ page: String, _ lines: Block...) throws {
        var p = try XCTUnwrap(s.readPage(page)); p.blocks += lines; try s.savePage(p)
    }

    // MARK: a move that stopped (F1)

    func testAMoveOfSeveralLinesWithinAWorkspaceThatStopsHalfWayIsFinishedByAskingAgain() throws {
        let s = store(), w = writer(s), a = try list(w, "A"), b = try list(w, "B"), x = try list(w, "X")
        let one = try task(w, a, "one"), two = try task(w, b, "two")
        try note(w, two, "its note")
        try failNextWrite(of: s.pageFile(b))
        XCTAssertThrowsError(try w.moveLines([one, two], to: x))
        XCTAssertEqual(words(s, b), ["two"]); XCTAssertEqual(words(s, x), ["one", "two"])

        XCTAssertEqual(try w.moveLines([one, two], to: x), 1)

        XCTAssertEqual(words(s, b), []); XCTAssertEqual(words(s, x), ["one", "two"])
        XCTAssertEqual(words(s, two), ["its note"])
    }

    /// The other way out of it: the person deletes the line that should not be there.
    func testDeletingOneOfTwoLinesWithOneIdKeepsWhatTheOtherHas() throws {
        let ways: [(String, (WorkspaceWriter, String, String) throws -> Void)] = [
            ("a line", { w, page, _ in try w.removeBlock(pageId: page, index: 0) }),
            ("converted", { w, page, _ in try w.convertBlock(pageId: page, index: 0, to: NodeType.bullet) }),
            ("its list", { w, page, _ in try w.deletePage(page) }),
        ]
        for (what, go) in ways {
            let s = store(), w = writer(s), b = try list(w, "B"), x = try list(w, "X"), t = try task(w, x, "task")
            let child = try task(w, t, "child")
            try note(w, child, "deeper")
            _ = try w.addEvent(to: x, title: "", time: nine, forTaskId: t)
            let line = s.readPage(x)!.blocks[0]
            try write(s, b, line)
            try go(w, b, t)
            XCTAssertEqual(words(s, x), ["task", ""], what)
            XCTAssertEqual(words(s, t), ["child"], what)
            XCTAssertEqual(words(s, child), ["deeper"], what)
        }
    }

    func testADrawingOnTwoLinesStaysUntilTheLastOfThemGoes() throws {
        let s = store(), w = writer(s), a = try list(w, "A"), b = try list(w, "B")
        let ink = try w.addBlock(to: a, type: NodeType.ink, text: "")
        s.writeInk(ink, [Data([1])])
        try write(s, b, .ink(id: ink, indent: 0))
        try w.removeBlock(pageId: a, index: 0)
        XCTAssertTrue(exists(s.inkFile(ink)))
        try w.removeBlock(pageId: b, index: 0)
        XCTAssertFalse(exists(s.inkFile(ink)))
    }

    /// Which may have the other line.
    func testWhileAPageCannotBeReadWhatALineHadIsLeft() throws {
        let s = store(), w = writer(s), a = try list(w, "A"), b = try list(w, "B"), t = try task(w, a, "task"), child = try task(w, t, "child")
        try note(w, child, "deeper")
        let shut = s.pageFile(b).path
        try FileManager.default.setAttributes([.posixPermissions: 0], ofItemAtPath: shut)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o644], ofItemAtPath: shut) }
        try w.removeBlock(pageId: a, index: 0)
        XCTAssertEqual(words(s, a), [])
        XCTAssertEqual(words(s, child), ["deeper"])
        try w.deletePage(t)
        XCTAssertFalse(exists(s.pageFile(t)))
        XCTAssertEqual(words(s, child), ["deeper"])
    }

    // MARK: a line with the id of a page that is not its own (F2)

    /// A list with a task on it, and a line under another task that has the list's id.
    private func stolen(_ kind: String) throws -> (s: WorkspaceStore, w: WorkspaceWriter, home: String, task: String, other: String) {
        let s = store(), w = writer(s), home = try list(w, "Home"), t = try task(w, home, "task"), other = try list(w, "Other")
        try note(w, t, "a note")
        try note(w, try task(w, other, "private"), "its note")
        let id = kind == "its own list" ? home : other
        try write(s, t, kind == "an event" ? .event(EventRef(id: id, title: "x", time: nine))
                      : kind == "a drawing" ? .ink(id: id, indent: 0) : .task(TaskRef(id: id, title: "x")))
        return (s, w, home, t, other)
    }

    func testDeletingATaskDoesNotTakeAListALineOnItNames() throws {
        for kind in ["a task", "an event", "a drawing", "its own list"] {
            for way in ["line", "selection", "the inner line"] {
                let e = try stolen(kind), other = words(e.s, e.other)
                switch way {
                case "line": try e.w.removeBlock(pageId: e.home, index: 0)
                case "selection": try e.w.removeLines([e.task])
                default: try e.w.removeBlock(pageId: e.task, index: 1)
                }
                XCTAssertEqual(words(e.s, e.other), other, "\(kind), \(way)")
                XCTAssertNotNil(e.s.readPage(e.home), "\(kind), \(way)")
                XCTAssertEqual(files(e.s).count, way == "the inner line" ? 4 : 3, "\(kind), \(way): and what is its own has gone")
            }
        }
    }

    func testAMoveIsRefusedWhenALineOnItNamesAListOrAnotherLinesPage() throws {
        for kind in ["a task", "an event", "its own list", "a page another line has"] {
            for several in [false, true] {
                let e = try stolen(kind == "a page another line has" ? "a task" : kind), to = store("shared"), d = writer(to), target = try list(d, "Theirs")
                if kind == "a page another line has" {
                    var p = e.s.readPage(e.task)!
                    guard case let .task(other) = e.s.readPage(e.other)!.blocks[0] else { return XCTFail("no task") }
                    p.blocks[1] = .task(TaskRef(id: other.id, title: "x")); try e.s.savePage(p)
                }
                let here = all(e.s), there = all(to)
                XCTAssertThrowsError(try several ? _ = WorkspaceMove.moveLines([e.task], to: target, from: e.w, to: d)
                                                 : WorkspaceMove.move(nodeId: e.task, toList: target, from: e.w, to: d), kind) {
                    XCTAssertTrue($0 is WorkspaceMove.Refused, "\($0)")
                }
                XCTAssertEqual(all(e.s), here, kind); XCTAssertEqual(all(to), there, kind)
            }
        }
    }

    /// A page filed under the wrong parent, as a line moved in another editor leaves it, is still its line's.
    func testATasksPageGoesWithItWhateverItsParentSays() throws {
        let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "task"), to = store("shared"), d = writer(to), target = try list(d)
        try note(w, t, "a note")
        try w.editPage(t) { var p = $0; p.parent = "somewhere-else"; return p }
        try WorkspaceMove.move(nodeId: t, toList: target, from: w, to: d)
        XCTAssertEqual(words(to, t), ["a note"])
        XCTAssertEqual(files(s), ["\(l).md"])
    }

    func testMovingALineWithAListsIdDoesNotFileTheListUnderWhereItWent() throws {
        let e = try stolen("a task"), x = try list(e.w, "X"), before = try Data(contentsOf: e.s.pageFile(e.other))
        try e.w.moveLines([e.other], to: x)
        XCTAssertEqual(try Data(contentsOf: e.s.pageFile(e.other)), before)
    }

    func testAFinishedLineWithAListsIdDoesNotSendTheListToTheArchive() throws {
        let s = store(), w = writer(s), l = try list(w), other = try list(w, "Other")
        try note(w, other, "private")
        try write(s, l, .task(TaskRef(id: other, title: "x", status: .done, doneAt: LocalDate("2026-01-01"))))
        XCTAssertEqual(try w.archiveFinished(before: LocalDate("2026-06-01")!) { _ in false }, 0)
        XCTAssertEqual(words(s, other), ["private"])
    }

    // MARK: pictures (F11)

    func testAPictureOnLinesOfTwoPagesGoesWithBoth() throws {
        let s = store(), w = writer(s), a = try list(w, "A"), b = try list(w, "B"), to = store("shared"), d = writer(to), target = try list(d)
        s.writeImage("pic", Data([1]))
        let one = try task(w, a, "one"), two = try task(w, b, "two")
        for page in [a, b] { _ = try w.addBlock(to: page, type: NodeType.image, text: "pic", indent: 1) }
        XCTAssertEqual(try WorkspaceMove.moveLines([one, two], to: target, from: w, to: d), 2)
        XCTAssertFalse(exists(s.imageFile("pic")))
        XCTAssertTrue(exists(to.imageFile("pic")))
    }

    func testAFolderNamedLikeAPageDoesNotKeepEveryPicture() throws {
        let s = store(), w = writer(s), l = try list(w)
        s.writeImage("pic", Data([1]))
        _ = try w.addBlock(to: l, type: NodeType.image, text: "pic")
        try FileManager.default.createDirectory(at: s.pagesDir.appendingPathComponent("x.md"), withIntermediateDirectories: true)
        try w.removeBlock(pageId: l, index: 0)
        XCTAssertFalse(exists(s.imageFile("pic")))
    }

    // MARK: labels (F10)

    func testALabelWhoseLinesCouldNotAllBeSavedIsStillALabelAndCanBeDeletedAgain() throws {
        let s = store(), w = writer(s), a = try list(w, "A"), b = try list(w, "B")
        for page in [a, b] { _ = try w.addBlock(to: page, type: NodeType.task, text: "t", labels: ["old"]) }
        try w.upsertLabel("old")
        var told = 0
        w.onChange = { _ in told += 1 }
        let last = [a, b].max()!
        try failNextWrite(of: s.pageFile(last))
        XCTAssertThrowsError(try w.deleteLabel("old"))
        XCTAssertEqual(s.readLabels().map(\.name), ["old"])
        XCTAssertEqual(told, 1, "the page that did change is still to be synced")
        XCTAssertEqual(try w.deleteLabel("old"), 1)
        XCTAssertEqual(s.readLabels().map(\.name), [])
    }

    // MARK: a page that goes while it is written to (F5)

    func testALineForAPageThatGoesBeforeItIsWrittenIsNotReportedAsAdded() throws {
        for event in [false, true] {
            let s = store(), w = writer(s), l = try list(w), lock = WorkspaceLock(root: s.root)
            var said: Error?
            lock.lock()
            // It finds the page, and then waits for the lock to write to it.
            let adding = elsewhere {
                do { if event { _ = try w.addEvent(to: l, title: "x", time: self.nine) } else { _ = try w.addBlock(to: l, type: NodeType.task, text: "x") } } catch { said = error }
            }
            try FileManager.default.removeItem(at: s.pageFile(l))
            lock.unlock()
            adding.wait()
            XCTAssertTrue(said is WorkspaceWriter.NotHere, "\(String(describing: said))")
            XCTAssertFalse(exists(s.pageFile(l)))
        }
    }

    // MARK: everything that writes waits its turn (F3)

    func testEveryWriterWaitsForTheLock() throws {
        let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "task")
        try w.upsertLabel("had")
        let ways: [(String, () throws -> Void)] = [
            ("a new list", { _ = try w.createTopLevel(type: NodeType.list, title: "New") }),
            ("a label", { try w.upsertLabel("new") }),
            ("a colour", { try w.setLabelColor("had", 1) }),
            ("a label deleted", { try w.deleteLabel("had") }),
            ("rules", { try w.writeSmartList(WorkspaceSeeder.highPriorityDef(nodeId: "smart", inbox: l)) }),
            ("a drawing", { try w.writeInk("ink", [Data([1])]) }),
            ("a picture", { try w.saveImage("pic", Data([1])) }),
            ("a session", { try w.appendFocus("line", month: "2026-01") }),
            ("the archive setting", { try w.setArchiveAfterDays(3) }),
            ("a page deleted", { try w.deletePage(t) }),
        ]
        for (what, go) in ways {
            let lock = WorkspaceLock(root: s.root), before = all(s)
            lock.lock()
            let writing = elsewhere { do { try go() } catch { XCTFail("\(what): \(error)") } }
            let during = all(s)
            lock.unlock()
            writing.wait()
            XCTAssertEqual(during, before, what)
            if what != "a page deleted" { XCTAssertNotEqual(all(s), before, what) }
        }
    }
}
