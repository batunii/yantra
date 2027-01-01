import XCTest
@testable import YantraCore

/// What the tests below need of a full disk and of a move that died.
class NothingLostCase: ReviewFixCase {
    /// Makes the next write of `file` fail, as a full disk would: its `.tmp` is taken. Once, because
    /// a write that fails clears its `.tmp` away.
    func failNextWrite(of file: URL) throws {
        try FileManager.default.createDirectory(at: URL(fileURLWithPath: file.path + ".tmp"), withIntermediateDirectories: true)
    }
    /// Every file of a workspace, path to bytes.
    func all(_ s: WorkspaceStore) -> [String: Data] { SyncEngine.tree(under: s.root).files }
    /// Puts a workspace's pages back as they were: what a move leaves when it dies after its copies.
    func putBack(_ files: [String: Data], in s: WorkspaceStore) throws {
        for (path, data) in files { try AtomicFile.write(data, to: s.root.appendingPathComponent(path)) }
    }
    func lines(_ s: WorkspaceStore, _ page: String) -> [String] { (s.readPage(page)?.blocks ?? []).map { PageCodec.encodeBlock($0) } }
    let nine = EventTime(start: LocalDateTime("2026-12-28T09:00")!, end: LocalDateTime("2026-12-28T10:00")!)
}

/// A move between workspaces takes nothing from one until it is all in the other, writes over nothing
/// there, and can be asked for again.
final class SafeMoveTests: NothingLostCase {
    private typealias Ends = (from: WorkspaceStore, to: WorkspaceStore, source: WorkspaceWriter, destination: WorkspaceWriter,
                              list: String, target: String, task: String, child: String, ink: String)

    /// A task with a note, a picture, a drawing and a subtask that holds a note of its own, and a list
    /// in the other workspace that already has a line on it.
    private func ends() throws -> Ends {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        _ = try task(destination, target, "already here")
        let t = try task(source, l, "task")
        _ = try source.addBlock(to: t, type: NodeType.paragraph, text: "a note")
        let child = try task(source, t, "child")
        _ = try source.addBlock(to: child, type: NodeType.paragraph, text: "a deeper note")
        from.writeImage("pic", Data([9, 9]))
        _ = try source.addBlock(to: t, type: NodeType.image, text: "pic")
        let ink = try source.addBlock(to: child, type: NodeType.ink, text: "")
        from.writeInk(ink, [Data([1, 2, 3])])
        return (from, to, source, destination, l, target, t, child, ink)
    }

    /// Both ways in: one task, and a selection.
    private let ways: [(name: String, go: (Ends) throws -> Void)] = [
        ("one", { try WorkspaceMove.move(nodeId: $0.task, toList: $0.target, from: $0.source, to: $0.destination) }),
        ("several", { try WorkspaceMove.moveLines([$0.task], to: $0.target, from: $0.source, to: $0.destination) }),
    ]

    private func assertMoved(_ e: Ends, _ way: String, line: UInt = #line) {
        XCTAssertEqual(words(e.from, e.list), [], way, line: line)
        XCTAssertEqual(words(e.to, e.target), ["already here", "task"], way, line: line)
        XCTAssertEqual(words(e.to, e.task), ["a note", "child", "·"], way, line: line)
        XCTAssertEqual(words(e.to, e.child), ["a deeper note", "·"], way, line: line)
        XCTAssertEqual(e.to.readPage(e.task)?.parent, e.target, way, line: line)
        XCTAssertEqual(e.to.readInk(e.ink), [Data([1, 2, 3])], way, line: line)
        XCTAssertEqual(try? Data(contentsOf: e.to.imageFile("pic")), Data([9, 9]), way, line: line)
        XCTAssertEqual(files(e.from), ["\(e.list).md"], way, line: line)
    }

    func testAMoveCarriesEverythingAndLeavesNothingBehind() throws {
        for way in ways { let e = try ends(); try way.go(e); assertMoved(e, way.name) }
    }

    func testAFullDiskAtAnyFileOfTheMoveLeavesBothWorkspacesAsTheyWere() throws {
        let each: [(String, (Ends) -> URL)] = [
            ("the task's page", { $0.to.pageFile($0.task) }), ("the child's page", { $0.to.pageFile($0.child) }),
            ("the picture", { $0.to.imageFile("pic") }), ("the drawing", { $0.to.inkFile($0.ink) }),
            ("the list it goes to", { $0.to.pageFile($0.target) }), ("the list it leaves", { $0.from.pageFile($0.list) }),
        ]
        for way in ways {
            for (what, file) in each {
                let e = try ends(), here = all(e.from), there = all(e.to)
                try failNextWrite(of: file(e))
                XCTAssertThrowsError(try way.go(e), "\(way.name): \(what)")
                XCTAssertEqual(all(e.from), here, "\(way.name): \(what), where it was")
                XCTAssertEqual(all(e.to), there, "\(way.name): \(what), where it was going")
                // And there is nothing in the way of asking again.
                try way.go(e)
                assertMoved(e, "\(way.name): \(what)")
            }
        }
    }

    /// Every file the other workspace is to hold, and every folder that names one, before anything goes
    /// from here. Also the copies an earlier move left when it was killed, which are not written again.
    func testEverythingACopyNeedsIsOnTheDiskBeforeAnythingIsRemoved() throws {
        defer { AtomicFile.settling = { _ in } }
        for way in ways {
            for again in [false, true] {
                let e = try ends(), before = all(e.from), what = "\(way.name), again: \(again)"
                if again { try way.go(e); try putBack(before, in: e.from) }
                var settled: [String] = [], gone = false
                AtomicFile.settling = { urls in
                    settled += urls.map(\.standardizedFileURL.path)
                    if self.all(e.from) != before { gone = true }
                }
                try way.go(e)
                AtomicFile.settling = { _ in }
                let to = e.to
                let files = [to.pageFile(e.target), to.pageFile(e.task), to.pageFile(e.child), to.inkFile(e.ink), to.imageFile("pic")]
                for url in files + [to.pagesDir, to.root] {
                    XCTAssertTrue(settled.contains(url.standardizedFileURL.path), "\(url.lastPathComponent), \(what)")
                }
                XCTAssertFalse(gone, what)
                assertMoved(e, what)
            }
        }
    }

    func testAMoveThatDiedHalfWayIsFinishedByAskingAgainWithOneLineAndNotTwo() throws {
        for way in ways {
            let e = try ends(), here = all(e.from)
            try way.go(e)
            try putBack(here, in: e.from)
            XCTAssertEqual(words(e.from, e.list), ["task"])
            try way.go(e)
            assertMoved(e, way.name)
        }
    }

    /// The same, from before the line was put down: only files are there, and the list is another one.
    func testCopiesLeftWithNoLineAreTakenUpByTheNextMove() throws {
        for way in ways {
            var e = try ends()
            let here = all(e.from), before = all(e.to)
            try way.go(e)
            try putBack(here, in: e.from); try putBack(before, in: e.to)
            e.target = try list(e.destination, "Another")
            _ = try task(e.destination, e.target, "already here")
            try way.go(e)
            assertMoved(e, way.name)
        }
    }

    /// A paragraph has no id to be known by, so it arrives again: under its task, whatever is last there.
    func testWhatIsIndentedUnderATaskArrivesAgainUnderThatTask() throws {
        let from = store(), to = store("shared"), source = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        let t = try task(source, l, "task")
        _ = try source.addBlock(to: l, type: NodeType.bullet, text: "under it", indent: 1)
        let here = all(from)
        XCTAssertEqual(try WorkspaceMove.moveLines([t], to: target, from: source, to: destination), 1)
        try putBack(here, in: from)
        _ = try task(destination, target, "added there since")
        XCTAssertEqual(try WorkspaceMove.moveLines([t], to: target, from: source, to: destination), 1)
        XCTAssertEqual(words(to, target), ["task", "under it", "under it", "added there since"])
        XCTAssertEqual(to.readPage(target)?.blocks.map(\.indent), [0, 1, 1, 0])
        XCTAssertEqual(words(from, l), [])
    }

    /// What is there already may only look the same. Taken for the line that is moving, that line is lost.
    func testLinesWithNoIdAlwaysArriveWhateverIsThere() throws {
        for kind in [NodeType.bullet, NodeType.image] {
            let from = store(), to = store("shared"), source = writer(from), destination = writer(to)
            let l = try list(source), target = try list(destination, "Theirs")
            for (s, w, page) in [(from, source, l), (to, destination, target)] {
                s.writeImage("x", Data([1])); s.writeImage("y", Data([1]))
                for text in ["x", "y"] { _ = try w.addBlock(to: page, type: kind, text: text) }
            }
            let two = lines(to, target)
            XCTAssertEqual(try WorkspaceMove.moveLines(["\(l)~0", "\(l)~1"], to: target, from: source, to: destination), 2)
            XCTAssertEqual(lines(to, target), two + two, kind)
            XCTAssertEqual(words(from, l), [], kind)
        }
    }

    /// A task of the same id and words in another workspace may be a copied file, and is not this move's.
    func testAMoveWithinAWorkspaceTouchesNoOther() throws {
        let e = try ends(), here = all(e.from), other = try list(e.destination, "Other")
        try ways[0].go(e)
        try putBack(here, in: e.from)
        try WorkspaceMove.move(nodeId: e.task, toList: other, from: e.destination, to: e.destination)
        XCTAssertEqual(all(e.from), here)
        XCTAssertEqual(words(e.to, other), ["task"])
    }

    func testACopyEditedSinceTheMoveDiedIsNotWrittenOver() throws {
        for way in ways {
            let e = try ends(), here = all(e.from)
            try way.go(e)
            try putBack(here, in: e.from)
            _ = try e.destination.addBlock(to: e.child, type: NodeType.paragraph, text: "written there since")
            let there = all(e.to)
            XCTAssertThrowsError(try way.go(e), way.name) { XCTAssertTrue($0 is WorkspaceMove.Refused, "\($0)") }
            XCTAssertEqual(all(e.to), there, way.name)
            XCTAssertEqual(all(e.from), here, way.name)
        }
    }

    func testAPictureOrDrawingOfTheSameNameThatDiffersIsNotWrittenOver() throws {
        for way in ways {
            for what in ["picture", "drawing"] {
                let e = try ends(), here = all(e.from)
                if what == "picture" { e.to.writeImage("pic", Data([1])) } else { e.to.writeInk(e.ink, [Data([7])]) }
                let there = all(e.to)
                XCTAssertThrowsError(try way.go(e), "\(way.name) \(what)")
                XCTAssertEqual(all(e.to), there, "\(way.name) \(what)")
                XCTAssertEqual(all(e.from), here, "\(way.name) \(what)")
            }
        }
    }

    /// Two lines may show one picture, and a move that fails must not take away the other one's.
    func testAPictureThatIsAlreadyThereIsSharedAndStaysWhenTheMoveFails() throws {
        for way in ways {
            let e = try ends()
            e.to.writeImage("pic", Data([9, 9]))
            let there = all(e.to)
            try failNextWrite(of: e.to.pageFile(e.target))
            XCTAssertThrowsError(try way.go(e))
            XCTAssertEqual(all(e.to), there, way.name)
            try way.go(e)
            assertMoved(e, way.name)
        }
    }

    func testASharedLineWearingTheIdOfSomethingElseThereCannotTakeItOver() throws {
        for way in ways {
            for withPage in [false, true] {
                for victim in ["a page", "a line", "an event"] {
                    var e = try ends()
                    let mine = try list(e.destination, "Mine")
                    switch victim {
                    case "a page": e.task = mine
                    case "a line": e.task = try task(e.destination, mine, "private")
                    default: e.task = try e.destination.addEvent(to: mine, title: "private", time: nine)
                    }
                    // Written here by whoever shares it: once with no page of its own, once with one.
                    try e.source.editPage(e.list) { [e] in var p = $0; p.blocks = [.task(TaskRef(id: e.task, title: "theirs"))]; return p }
                    if withPage {
                        e.from.writePage(PageDoc(id: e.task, type: NodeType.task, parent: e.list, title: nil, modifiedAt: Date(), device: nil,
                                                 blocks: [.prose("theirs")]))
                    }
                    let here = all(e.from), there = all(e.to)
                    XCTAssertThrowsError(try way.go(e), "\(way.name) \(victim) \(withPage)")
                    XCTAssertEqual(all(e.to), there, "\(way.name) \(victim) \(withPage)")
                    XCTAssertEqual(all(e.from), here, "\(way.name) \(victim) \(withPage)")
                }
            }
        }
    }

    /// A meeting's notes are on the event's own page, and the event is a line on the task's.
    func testAnEventsNotesGoWithTheTaskThatHoldsIt() throws {
        for way in ways {
            let e = try ends()
            let event = try e.source.addEvent(to: e.child, title: "meeting", time: nine)
            _ = try e.source.addBlock(to: event, type: NodeType.paragraph, text: "what was said")
            let sketch = try e.source.addBlock(to: event, type: NodeType.ink, text: "")
            e.from.writeInk(sketch, [Data([5])])
            try way.go(e)
            XCTAssertEqual(words(e.to, event), ["what was said", "·"], way.name)
            XCTAssertEqual(e.to.readPage(event)?.parent, e.child, way.name)
            XCTAssertEqual(e.to.readInk(sketch), [Data([5])], way.name)
            XCTAssertEqual(files(e.from), ["\(e.list).md"], way.name)
            XCTAssertEqual(WorkspaceIndex.read(e.from).problems, [], way.name)
            XCTAssertEqual(WorkspaceIndex.read(e.to).problems, [], way.name)
        }
    }

    /// A file this build cannot read was taken for no file at all: not copied, and then deleted.
    func testAFileThatCannotBeReadStopsTheMove() throws {
        for way in ways {
            let e = try ends(), there = all(e.to), page = e.from.pageFile(e.child)
            try FileManager.default.setAttributes([.posixPermissions: 0], ofItemAtPath: page.path)
            defer { try? FileManager.default.setAttributes([.posixPermissions: 0o644], ofItemAtPath: page.path) }
            XCTAssertThrowsError(try way.go(e), way.name)
            XCTAssertTrue(exists(page), way.name)
            XCTAssertEqual(words(e.from, e.list), ["task"], way.name)
            XCTAssertEqual(all(e.to), there, way.name)
        }
    }

    func testADrawingThisBuildCannotReadIsCarriedByteForByte() throws {
        for way in ways {
            let e = try ends(), strange = Data("a newer kind of drawing".utf8)
            try strange.write(to: e.from.inkFile(e.ink))
            try way.go(e)
            XCTAssertEqual(try? Data(contentsOf: e.to.inkFile(e.ink)), strange, way.name)
            XCTAssertFalse(exists(e.from.inkFile(e.ink)), way.name)
        }
    }

    func testAFailedMoveToATaskWithNoPageLeavesItWithNone() throws {
        let e = try ends()
        let holder = try task(e.destination, e.target, "holder")
        let there = all(e.to)
        try failNextWrite(of: e.from.pageFile(e.list))
        XCTAssertThrowsError(try WorkspaceMove.moveLines([e.task], to: holder, from: e.source, to: e.destination))
        XCTAssertEqual(all(e.to), there)
    }

    /// Lines from two pages: the first page's have gone when the second page cannot be written.
    func testAMoveThatStopsBetweenTwoPagesKeepsEveryLineSomewhereAndCanBeFinished() throws {
        let e = try ends()
        let second = try list(e.source, "Second"), other = try task(e.source, second, "other")
        var told: [WorkspaceWriter.Change] = []
        e.source.onChange = { told.append($0) }
        try failNextWrite(of: e.from.pageFile(second))
        let go = { try WorkspaceMove.moveLines([e.task, other], to: e.target, from: e.source, to: e.destination) }
        XCTAssertThrowsError(try go())
        XCTAssertEqual(words(e.from, second), ["other"])
        XCTAssertEqual(words(e.to, e.target), ["already here", "task", "other"])
        XCTAssertEqual(words(e.to, e.task), ["a note", "child", "·"])
        XCTAssertFalse(told.isEmpty, "the page that did change is still to be synced")
        XCTAssertEqual(try go(), 1)
        XCTAssertEqual(words(e.from, second), [])
        XCTAssertEqual(words(e.to, e.target), ["already here", "task", "other"])
    }

    // MARK: within one workspace

    func testAFullDiskDoesNotLoseALineMovedWithinAWorkspace() throws {
        for several in [false, true] {
            let s = store(), w = writer(s)
            let l = try list(w), target = try list(w, "Target"), t = try task(w, l, "task")
            let go = { if several { _ = try w.moveLines([t], to: target) } else { try w.moveTask(t, toList: target) } }
            try failNextWrite(of: s.pageFile(target))
            XCTAssertThrowsError(try go())
            XCTAssertEqual(words(s, l), ["task"])
            XCTAssertEqual(words(s, target), [])
            try failNextWrite(of: s.pageFile(l))
            XCTAssertThrowsError(try go())
            XCTAssertEqual(words(s, l), ["task"])
            XCTAssertEqual(words(s, target), [])
            // Killed between the two writes, the line is on both; asked again, it is on one.
            let here = try Data(contentsOf: s.pageFile(l))
            try go()
            try here.write(to: s.pageFile(l))
            try go()
            XCTAssertEqual(words(s, l), [])
            XCTAssertEqual(words(s, target), ["task"])
        }
    }
}

/// Everywhere else something is written and then something is removed.
final class WriteThenRemoveTests: NothingLostCase {
    private func finished(_ w: WorkspaceWriter, _ page: String, _ title: String) throws -> String {
        let t = try task(w, page, title)
        try w.editTask(t) { var x = $0; x.status = .done; x.doneAt = LocalDate("2026-01-01"); return x }
        return t
    }
    private func archive(_ w: WorkspaceWriter) throws -> Int { try w.archiveFinished(before: LocalDate("2026-12-01")!) { _ in false } }

    func testAnEditThatCouldNotBeSavedSaysSo() throws {
        let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "before")
        let here = all(s)
        var told = 0
        w.onChange = { _ in told += 1 }
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.setTitle(t, "after"))
        XCTAssertEqual(all(s), here)
        XCTAssertEqual(told, 0)
        try failNextWrite(of: s.inkFile("sketch"))
        XCTAssertThrowsError(try w.writeInk("sketch", [Data([1])]))
    }

    func testAFullDiskWhileArchivingLosesNoLine() throws {
        for file in ["archive", "page"] {
            let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done")
            _ = try w.addBlock(to: t, type: NodeType.paragraph, text: "its note")
            try failNextWrite(of: file == "archive" ? s.archiveFile(l) : s.pageFile(l))
            XCTAssertThrowsError(try archive(w), file)
            XCTAssertEqual(words(s, l), ["done"], file)
            XCTAssertEqual(words(s, t), ["its note"], file)
            XCTAssertEqual(try archive(w), 1, file)
            XCTAssertEqual(words(s, l), [], file)
            XCTAssertEqual(s.readArchivedLines(l).count, 1, file)
            XCTAssertTrue(exists(s.archivedPageFile(t)), file)
        }
    }

    /// Lines written by hand have no id, and one finished among them took every other one with it.
    func testArchivingAFinishedLineWithNoIdLeavesTheOpenOnes() throws {
        let s = store(), w = writer(s), l = try list(w)
        try w.editPage(l) {
            var p = $0
            p.blocks = [.task(TaskRef(id: "", title: "open")), .task(TaskRef(id: "", title: "done", status: .done, doneAt: LocalDate("2026-01-01")))]
            return p
        }
        XCTAssertEqual(try archive(w), 1)
        XCTAssertEqual(words(s, l), ["open"])
        XCTAssertEqual(s.readArchivedLines(l).count, 1)
    }

    /// Whichever page the sweep comes to first.
    func testAFinishedSubtaskGoesWithItsTaskAndLeavesNoPageBehind() throws {
        for (first, second) in [("a", "b"), ("b", "a")] {
            let s = store(), w = writer(s), done = { TaskRef(id: $0, title: $1, status: .done, doneAt: LocalDate("2026-01-01")) }
            func page(_ id: String, _ type: String, _ parent: String?, _ line: Block) -> PageDoc {
                PageDoc(id: id, type: type, parent: parent, title: parent == nil ? "List" : nil, modifiedAt: Date(), device: nil, blocks: [line])
            }
            s.writePage(page(first, NodeType.list, nil, .task(done(second, "task"))))
            s.writePage(page(second, NodeType.task, first, .task(done("c", "subtask"))))
            _ = try archive(w)
            XCTAssertEqual(files(s), ["\(first).md"], "the list is \(first)")
            XCTAssertTrue(exists(s.archivedPageFile(second)))
        }
    }

    func testAFullDiskWhileRestoringLosesNoLine() throws {
        for file in ["page", "archive"] {
            let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done"), other = try finished(w, l, "other")
            _ = try w.addBlock(to: t, type: NodeType.paragraph, text: "its note")
            XCTAssertEqual(try archive(w), 2)
            try failNextWrite(of: file == "archive" ? s.archiveFile(l) : s.pageFile(l))
            XCTAssertThrowsError(try w.restoreArchived(pageId: l, which: [t]), file)
            XCTAssertEqual(s.readArchivedLines(l).count, 2, file)
            XCTAssertEqual(try w.restoreArchived(pageId: l, which: [t]), 1, file)
            XCTAssertEqual(words(s, l), ["done"], file)
            XCTAssertEqual(words(s, t), ["its note"], file)
            XCTAssertEqual(s.readArchivedLines(l).count, 1, file)
            XCTAssertTrue(s.readArchivedLines(l)[0].contains(other), file)
        }
    }

    /// Another device wrote on the page while it was archived here, and a sync brought it back.
    func testRestoringDoesNotReplaceAPageThatIsLive() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done")
        _ = try w.addBlock(to: t, type: NodeType.paragraph, text: "archived")
        XCTAssertEqual(try archive(w), 1)
        s.writePage(PageDoc(id: t, type: NodeType.task, parent: l, title: nil, modifiedAt: Date(), device: nil, blocks: [.prose("newer")]))
        let here = all(s)
        XCTAssertEqual(try w.restoreArchived(pageId: l, which: [t]), 0)
        XCTAssertEqual(all(s), here, "both are left as they are")
    }

    func testADrawingIsNotDeletedWhenItsLineCouldNotBe() throws {
        let s = store(), w = writer(s), l = try list(w)
        let ink = try w.addBlock(to: l, type: NodeType.ink, text: "")
        s.writeInk(ink, [Data([1])])
        let here = all(s)
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.removeBlock(pageId: l, index: 0))
        XCTAssertEqual(all(s), here)
        try w.removeBlock(pageId: l, index: 0)
        XCTAssertFalse(exists(s.inkFile(ink)))
    }

    func testSelectedLinesKeepTheirPagesWhenTheyCouldNotBeDeleted() throws {
        let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "task")
        _ = try w.addBlock(to: t, type: NodeType.paragraph, text: "a note")
        let here = all(s)
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.removeLines([t]))
        XCTAssertEqual(all(s), here)
    }

    func testAConvertedLineThatCouldNotBeSavedKeepsItsPage() throws {
        let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "task")
        s.writePage(PageDoc(id: t, type: NodeType.task, parent: l, title: nil, modifiedAt: Date(), device: nil, blocks: []))
        let here = all(s)
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.convertBlock(pageId: l, index: 0, to: NodeType.bullet))
        XCTAssertEqual(all(s), here)
    }

    func testAGroupWhoseListsCouldNotBeTakenOutOfItStays() throws {
        let s = store(), w = writer(s)
        let group = try w.createTopLevel(type: NodeType.group, title: "Group"), l = try list(w)
        try w.editPage(l) { var p = $0; p.parent = group; return p }
        let here = all(s)
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.deleteGroup(group))
        XCTAssertEqual(all(s), here)
    }

    func testAnOldFocusLogThatCouldNotBeCopiedIsKept() throws {
        let s = store()
        let old = s.root.appendingPathComponent("pomodoro/2026-09.log")
        for existing in [false, true] {
            try AtomicFile.write(Data("a session\n".utf8), to: old)
            let new = s.root.appendingPathComponent("focus/2026-09.log")
            if existing { try FileManager.default.createDirectory(at: new, withIntermediateDirectories: true) }   // cannot be written to
            else { try Data().write(to: s.root.appendingPathComponent("focus")) }                                 // cannot hold a log
            s.migrateLegacyFocusDir()
            XCTAssertEqual(try? Data(contentsOf: old), Data("a session\n".utf8), "\(existing)")
            try FileManager.default.removeItem(at: s.root.appendingPathComponent("focus"))
        }
        s.migrateLegacyFocusDir()
        XCTAssertEqual(s.readFocusLines(), ["a session"])
        XCTAssertFalse(exists(old))
    }

    func testASessionThatCouldNotBeLoggedSaysSo() throws {
        let s = store(), w = writer(s)
        try Data().write(to: s.root.appendingPathComponent("focus"))
        XCTAssertThrowsError(try w.appendFocus("line", month: "2026-09"))
    }

    func testAPictureIsKeptWhileAPageThatMayNameItCannotBeRead() throws {
        let s = store(), w = writer(s), l = try list(w), other = try list(w, "Other")
        s.writeImage("pic", Data([1]))
        for page in [l, other] { _ = try w.addBlock(to: page, type: NodeType.image, text: "pic") }
        try FileManager.default.setAttributes([.posixPermissions: 0], ofItemAtPath: s.pageFile(other).path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o644], ofItemAtPath: s.pageFile(other).path) }
        try w.removeBlock(pageId: l, index: 0)
        XCTAssertTrue(exists(s.imageFile("pic")))
    }
}
