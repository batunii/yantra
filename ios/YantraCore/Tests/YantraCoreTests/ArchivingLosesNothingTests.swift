import XCTest
@testable import YantraCore

/// Android's `ArchivingLosesNothingTest` (b5dab9c, 792ea5a), for what `WriteThenRemoveTests` does not
/// have. The sweep runs on launch, with nobody asking: whatever it takes has to be in the archive, and
/// one that stops anywhere has to be one that can be run again.
final class ArchivingLosesNothingTests: NothingLostCase {
    private let long = LocalDate("2026-01-01")!
    private func sweep(_ w: WorkspaceWriter) throws -> Int {
        try w.archiveFinished(before: LocalDate("2026-06-01")!) { WorkspaceIndex.read(w.store).hasOpenChildren($0) }
    }
    private func archived(_ s: WorkspaceStore, _ page: String) -> [String] { s.readArchivedLines(page).map { PageCodec.decodeBlock($0).text ?? "·" } }
    private func words(at file: URL) -> [String] {
        (try? Data(contentsOf: file)).map { PageCodec.decode(WorkspaceStore.decodeText($0)).blocks.map { $0.text ?? "·" } } ?? []
    }
    /// A page as somebody else's editor would leave it.
    private func byHand(_ s: WorkspaceStore, _ id: String, _ type: String, _ parent: String?, _ lines: String...) throws {
        let head = ["---", "id: \(id)", "type: \(type)", parent.map { "parent: \($0)" } ?? "title: List", "modified: 2026-12-01T00:00:00Z", "---", ""]
        try AtomicFile.write(Data(((head + lines).joined(separator: "\n") + "\n").utf8), to: s.pageFile(id))
    }
    private func finished(_ w: WorkspaceWriter, _ list: String, _ title: String, note: String? = nil) throws -> String {
        let t = try task(w, list, title)
        if let note { _ = try w.addBlock(to: t, type: NodeType.paragraph, text: note) }
        try w.completeTasks([t], today: long)
        return t
    }
    /// Two finished lines that say the same, and one that does not, as typed into the file.
    private let typed = ["by hand", "by hand", "by hand too"]
    private func typed(on list: String, _ w: WorkspaceWriter) throws {
        try w.editPage(list) { var p = $0; p.blocks += self.typed.map { .task(TaskRef(id: "", title: $0, status: .done, doneAt: self.long)) }; return p }
    }
    private func ids(_ s: WorkspaceStore, _ page: String) -> [String] {
        (s.readPage(page)?.blocks ?? []).map { if case let .task(t) = $0 { return t.id }; return "·" }
    }
    /// A folder nothing can be put into or taken out of, while `body` runs.
    private func locked(_ dir: URL, _ body: () throws -> Void) throws {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try? FileManager.default.setAttributes([.posixPermissions: 0o555], ofItemAtPath: dir.path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: dir.path) }
        try body()
    }

    // MARK: one id on two lines

    func testAnOpenLineCopiedFromAFinishedOneStaysAndSoDoesThePageTheyShare() throws {
        let s = store(), w = writer(s)
        try byHand(s, "list", NodeType.list, nil, "- [x] water the plants ^plants done:2026-01-01", "- [ ] water them again ^plants")
        try byHand(s, "plants", NodeType.task, "list", "which ones")
        try byHand(s, "other", NodeType.list, nil, "- [x] feed the cat ^cat done:2026-01-01")
        try byHand(s, "third", NodeType.list, nil, "- [ ] feed her again ^cat")
        try byHand(s, "cat", NodeType.task, "other", "half a tin")
        let here = all(s)

        XCTAssertEqual(try sweep(w), 0)

        XCTAssertEqual(all(s), here)
    }

    // MARK: an archived page that is there already

    func testATaskWhoseOlderNotesAreInTheArchiveIsNotArchivedOverThem() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done", note: "newer")
        try AtomicFile.write(Data("---\nid: \(t)\ntype: task\n---\nolder\n".utf8), to: s.archivedPageFile(t))
        let here = all(s)

        XCTAssertEqual(try sweep(w), 0)
        XCTAssertEqual(all(s), here)

        try s.moveToArchive(t)
        XCTAssertEqual(all(s), here, "nor by whoever else asks")
    }

    // MARK: a sweep that stops

    func testASweepThatStoppedHasToldWhatItWrote() throws {
        let s = store(), w = writer(s), l = try list(w)
        _ = try finished(w, l, "done")
        var told = 0
        w.onChange = { _ in told += 1 }
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try sweep(w))
        XCTAssertEqual(told, 1, "the archive has a line to sync")
    }

    /// The line changed between the sweep that stopped and the next. It is one task, and one line.
    func testALineTakesThePlaceOfTheOlderOneWithItsId() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done", note: "its note")
        s.writeArchivedLines(l, ["- [x] someone else ^other done:2025-01-01"])
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try sweep(w))
        XCTAssertEqual(archived(s, l), ["someone else", "done"])
        try w.editTask(t) { var task = $0; task.title = "done properly"; task.raw = nil; return task }
        XCTAssertEqual(try sweep(w), 1)
        XCTAssertEqual(archived(s, l), ["someone else", "done properly"])
        XCTAssertEqual(try w.restoreArchived(pageId: l, which: [t]), 1)
        XCTAssertEqual(ids(s, l), [t])
        XCTAssertEqual(words(s, t), ["its note"])
    }

    /// One line in the archive says the same from long ago. That is no proof that this one is there.
    func testALineWithNoIdIsArchivedThoughTheArchiveSaysTheSame() throws {
        let s = store(), w = writer(s), l = try list(w)
        try typed(on: l, w)
        XCTAssertEqual(try sweep(w), 3)
        try typed(on: l, w)
        XCTAssertEqual(try sweep(w), 3)
        XCTAssertEqual(archived(s, l), typed + typed)
        try typed(on: l, w)
        XCTAssertEqual(try w.restoreArchived(pageId: l, which: Set(s.readArchivedLines(l))), 6)
        XCTAssertEqual(words(s, l), typed + typed + typed)
    }

    func testASweepThatStoppedBeforeTheTasksPageIsFinishedByTheNext() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done", note: "its note")
        _ = try task(w, l, "open")
        try locked(s.archivedPageFile(t).deletingLastPathComponent()) { XCTAssertThrowsError(try sweep(w)) }
        XCTAssertEqual(words(s, l), ["open"])
        XCTAssertEqual(archived(s, l), ["done"])
        XCTAssertEqual(words(s, t), ["its note"])

        var told = 0
        w.onChange = { _ in told += 1 }
        XCTAssertEqual(try sweep(w), 0, "no line went")

        XCTAssertEqual(told, 1)
        XCTAssertFalse(exists(s.pageFile(t)), "a page is left that no line names")
        XCTAssertEqual(words(at: s.archivedPageFile(t)), ["its note"])
        XCTAssertEqual(archived(s, l), ["done"])
        XCTAssertEqual(try sweep(w), 0)
        XCTAssertEqual(told, 1, "and there is nothing more to do")
    }

    func testAPageWithNoLineThatHasOpenWorkOnItIsNotSweptAwayAfterItsLine() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done")
        XCTAssertEqual(try sweep(w), 1)
        // It was only a line here. Another device wrote on it meanwhile, and a sync brings the page.
        try byHand(s, t, NodeType.task, l, "- [ ] one more thing ^more")
        XCTAssertEqual(try sweep(w), 0)
        XCTAssertEqual(words(s, t), ["one more thing"])
    }

    /// The caller's index was read before the lock was taken.
    func testOpenWorkTheCallerHasNotSeenYetKeepsTheTask() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done")
        _ = try task(w, t, "just added")
        XCTAssertEqual(try w.archiveFinished(before: LocalDate("2026-06-01")!) { _ in false }, 0)
        XCTAssertEqual(words(s, l), ["done"])
    }

    /// It may hold the other line of an id, or the line of a page that looks as if it had none.
    func testNothingIsSweptWhileAPageCannotBeRead() throws {
        let s = store(), w = writer(s), l = try list(w), other = try list(w, "Other")
        _ = try finished(w, l, "done")
        try FileManager.default.setAttributes([.posixPermissions: 0], ofItemAtPath: s.pageFile(other).path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o644], ofItemAtPath: s.pageFile(other).path) }
        XCTAssertEqual(try sweep(w), 0)
        XCTAssertEqual(words(s, l), ["done"])
    }

    // MARK: putting back

    func testPuttingBackThatStopsAnywhereLosesNothingAndCanBeAskedAgain() throws {
        for step in ["the task's page", "the page", "the archive"] {
            let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done", note: "its note")
            try typed(on: l, w)
            _ = try finished(w, l, "other")
            XCTAssertEqual(try sweep(w), 5)
            let these = Set([t] + s.readArchivedLines(l).filter { $0.contains("by hand") })
            let ask = { try w.restoreArchived(pageId: l, which: these) }
            switch step {
            case "the task's page": try locked(s.archivedPageFile(t).deletingLastPathComponent()) { XCTAssertThrowsError(try ask()) }
            case "the page": try failNextWrite(of: s.pageFile(l)); XCTAssertThrowsError(try ask())
            default: try failNextWrite(of: s.archiveFile(l)); XCTAssertThrowsError(try ask())
            }
            XCTAssertEqual(archived(s, l), ["done"] + typed + ["other"], step)
            XCTAssertTrue(!words(s, l).contains("done") || exists(s.pageFile(t)), "\(step): a line is on its list without its page")
            XCTAssertEqual(words(s, t) + words(at: s.archivedPageFile(t)), ["its note"], step)

            XCTAssertEqual(try ask(), 4, step)
            // What has no id to be known by is there again, and nothing is lost.
            XCTAssertEqual(words(s, l), ["done"] + typed + (step == "the archive" ? typed : []), step)
            XCTAssertEqual(words(s, t), ["its note"], step)
            XCTAssertFalse(exists(s.archivedPageFile(t)), step)
            XCTAssertEqual(archived(s, l), ["other"], step)
        }
    }

    /// Whatever is live stays as it is, and so does what is archived.
    func testATaskThatIsLiveAlreadyIsLeftInTheArchive() throws {
        for what in ["on its list, saying something else", "on another list", "on another list as an event", "a page that differs"] {
            let s = store(), w = writer(s), l = try list(w), other = try list(w, "Other"), t = try finished(w, l, "done", note: "archived")
            XCTAssertEqual(try sweep(w), 1)
            let line = s.readArchivedLines(l)[0]
            switch what {
            case "on its list, saying something else": try byHand(s, l, NodeType.list, nil, "- [ ] done, but not quite ^\(t)")
            case "on another list": try byHand(s, other, NodeType.list, nil, line)
            case "on another list as an event": try w.editPage(other) { var p = $0; p.blocks = [.event(EventRef(id: t, title: "x", time: self.nine))]; return p }
            default: try byHand(s, t, NodeType.task, l, "newer")
            }
            let here = all(s)
            var told = 0
            w.onChange = { _ in told += 1 }
            for which in [t, line] { XCTAssertEqual(try w.restoreArchived(pageId: l, which: [which]), 0, what) }
            XCTAssertEqual(all(s), here, what)
            XCTAssertEqual(told, 0, what)
        }
    }

    /// As earlier versions could leave them.
    func testOneOfTwoArchivedLinesWithOneIdIsPutBackByItsWords() throws {
        let old = "- [x] old words ^t done:2026-01-01", new = "- [x] new words ^t done:2026-01-01"
        for (asked, comes, stays) in [(old, old, new), (new, new, old), ("t", new, old)] {
            let s = store(), w = writer(s), l = try list(w)
            s.writeArchivedLines(l, [old, new])
            XCTAssertEqual(try w.restoreArchived(pageId: l, which: [asked]), 1)
            XCTAssertEqual(lines(s, l), [comes]); XCTAssertEqual(s.readArchivedLines(l), [stays])
            XCTAssertEqual(try w.restoreArchived(pageId: l, which: [stays]), 0, "it is live now")
            XCTAssertEqual(s.readArchivedLines(l), [stays])
        }
    }

    func testNothingIsPutBackWhileAPageCannotBeRead() throws {
        let s = store(), w = writer(s), l = try list(w), other = try list(w, "Other"), t = try finished(w, l, "done")
        XCTAssertEqual(try sweep(w), 1)
        try FileManager.default.setAttributes([.posixPermissions: 0], ofItemAtPath: s.pageFile(other).path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o644], ofItemAtPath: s.pageFile(other).path) }
        XCTAssertThrowsError(try w.restoreArchived(pageId: l, which: [t]))
        XCTAssertEqual(words(s, l), []); XCTAssertEqual(archived(s, l), ["done"])
    }

    func testPuttingOneHandWrittenLineBackLeavesTheOthersArchived() throws {
        let s = store(), w = writer(s)
        try byHand(s, "list", NodeType.list, nil, "- [x] one done:2026-01-01", "- [x] two done:2026-01-01", "- [x] three done:2026-01-01")
        XCTAssertEqual(try sweep(w), 3)
        XCTAssertEqual(try w.restoreArchived(pageId: "list", which: [s.readArchivedLines("list")[1]]), 1)
        XCTAssertEqual(words(s, "list"), ["two"])
        XCTAssertEqual(archived(s, "list"), ["one", "three"])
    }

    func testALineArchivedTwiceComesBackOnce() throws {
        let s = store(), w = writer(s), l = try list(w), t = try finished(w, l, "done")
        XCTAssertEqual(try sweep(w), 1)
        s.writeArchivedLines(l, s.readArchivedLines(l) + s.readArchivedLines(l))
        _ = try w.restoreArchived(pageId: l, which: [t])
        XCTAssertEqual(words(s, l), ["done"])
        XCTAssertEqual(archived(s, l), [])
    }

    func testHandWrittenLinesComeBackFromTheArchive() throws {
        let s = store(), w = writer(s)
        try byHand(s, "list", NodeType.list, nil, "- [x] one done:2026-01-01", "- [ ] two", "- [x] three done:2026-01-01", "- [x] three done:2026-01-01")
        XCTAssertEqual(try sweep(w), 3)
        XCTAssertEqual(try String(contentsOf: s.archiveFile("list"), encoding: .utf8),
                       "- [x] one done:2026-01-01\n- [x] three done:2026-01-01\n- [x] three done:2026-01-01\n")
        XCTAssertEqual(try w.restoreArchived(pageId: "list", which: Set(s.readArchivedLines("list"))), 3)
        XCTAssertEqual(words(s, "list"), ["two", "one", "three", "three"])
        XCTAssertFalse(exists(s.archiveFile("list")))
    }

    // MARK: an event's notes

    func testDeletingATaskTakesTheNotesOfTheEventsOnIt() throws {
        let ways: [(String, (WorkspaceWriter, String, String) throws -> Void)] = [
            ("its line", { w, l, _ in try w.removeBlock(pageId: l, index: 0) }),
            ("a selection", { w, _, t in try w.removeLines([t]) }),
            ("its list", { w, l, _ in try w.deletePage(l) }),
        ]
        for (what, go) in ways {
            let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "task")
            let event = try w.addEvent(to: t, title: "Standup", time: nine)
            let under = try w.addBlock(to: event, type: NodeType.task, text: "what was said")
            _ = try w.addBlock(to: under, type: NodeType.paragraph, text: "in full")
            // And the time set aside for it, which goes when it does.
            let sitting = try w.addEvent(to: l, title: "", time: nine, forTaskId: t)
            _ = try w.addBlock(to: sitting, type: NodeType.paragraph, text: "how it went")
            try go(w, l, t)
            XCTAssertEqual(files(s).filter { $0 != "\(l).md" }, [], what)
        }
    }

    func testDeletingAnEventTakesItsNotes() throws {
        let ways: [(String, (WorkspaceWriter, String, String) throws -> Void)] = [
            ("as an event", { w, _, e in try w.deleteEvent(e) }),
            ("as a line", { w, l, _ in try w.removeBlock(pageId: l, index: 0) }),
        ]
        for (what, go) in ways {
            let s = store(), w = writer(s), l = try list(w), event = try w.addEvent(to: l, title: "Standup", time: nine)
            _ = try w.addBlock(to: event, type: NodeType.paragraph, text: "what was said")
            let here = all(s)
            try failNextWrite(of: s.pageFile(l))
            XCTAssertThrowsError(try go(w, l, event), what)
            XCTAssertEqual(all(s), here, what)
            try go(w, l, event)
            XCTAssertEqual(files(s), ["\(l).md"], what)
        }
    }
}
