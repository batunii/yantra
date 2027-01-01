import XCTest
@testable import YantraCore

/// A page's file whose `id:` is another page's: a file copied or edited by hand, or written by
/// whoever shares the repository. A page is saved to the file its id names, so writing this one back
/// wrote over the other.
final class MisfiledPageTests: NothingLostCase {
    /// A list with a task and an event, each with a file that says it is `mine`, which is a list with
    /// two lines and a page of its own under the first.
    private struct Case { let store: WorkspaceStore, writer: WorkspaceWriter, list: String, task: String, mine: String, other: String }

    private func misfile(_ s: WorkspaceStore, _ page: String, as id: String, holding lines: String = "- [ ] theirs ^in1\n") throws {
        try AtomicFile.write(Data("---\nid: \(id)\ntype: task\n---\n\(lines)".utf8), to: s.pageFile(page))
    }

    private func misfiled() throws -> Case {
        let s = store(), w = writer(s), l = try list(w), t = try task(w, l, "task")
        let mine = try list(w, "Mine"), other = try task(w, mine, "private")
        _ = try task(w, mine, "second")
        try misfile(s, t, as: mine)
        return Case(store: s, writer: w, list: l, task: t, mine: mine, other: other)
    }

    /// Each of these is asked of the page whose file says it is another, and changes nothing anywhere.
    func testNothingWrittenToAPageLandsOnTheOneItsFileNames() throws {
        let ways: [(String, (Case) throws -> Void)] = [
            ("a line", { _ = try $0.writer.addBlock(to: $0.task, type: NodeType.task, text: "x") }),
            ("an event", { [nine] in _ = try $0.writer.addEvent(to: $0.task, title: "x", time: nine) }),
            ("a picture", { _ = try $0.writer.pastePicture("pic", on: $0.task, at: 0) }),
            ("a new title", { try $0.writer.renamePage($0.task, "x") }),
            ("an edited line", { try $0.writer.editBlockText(pageId: $0.task, index: 0, text: "x") }),
            ("a removed line", { try $0.writer.removeBlock(pageId: $0.task, index: 0) }),
            ("a moved line", { try $0.writer.moveTask($0.other, toList: $0.task) }),
            ("moved lines", { try $0.writer.moveLines([$0.other], to: $0.task) }),
        ]
        for (what, go) in ways {
            let c = try misfiled(), here = all(c.store)
            XCTAssertThrowsError(try go(c), what) { XCTAssertTrue("\($0)".contains("another page"), "\(what): \($0)") }
            XCTAssertEqual(all(c.store), here, what)
        }
    }

    /// The lines of the page that is not itself are at other numbers than the lines of the one it names.
    func testALineOnItIsNotTakenForTheLineAtThatPlaceOnTheOther() throws {
        let ways: [(String, (Case) throws -> Void)] = [
            ("moved", { try $0.writer.moveTask("in1", toList: $0.list) }),
            ("ticked", { try $0.writer.setDone("in1", true) }),
            ("an event deleted", { try $0.writer.deleteEvent("ev1") }),
            ("deleted", { try $0.writer.removeLines(["in1"]) }),
            ("archived", { _ = try $0.writer.archiveFinished(before: LocalDate("2030-01-01")!) { _ in false } }),
            ("untagged", { try $0.writer.deleteLabel("tag") }),
            ("its time dropped", { try $0.writer.dropSittings(for: "in1") }),
        ]
        for (what, go) in ways {
            let c = try misfiled()
            let lines: [Block] = [.event(EventRef(id: "ev1", title: "e", time: nine)), .task(TaskRef(id: "in1", title: "theirs", labels: ["tag"])),
                                  .task(TaskRef(id: "in2", title: "done", status: .done, doneAt: LocalDate("2026-01-01")!)),
                                  .event(EventRef(id: "ev2", title: "", time: nine, forTaskId: "in1"))]
            try misfile(c.store, c.task, as: c.mine,
                        holding: lines.map { PageCodec.encodeBlock($0) + "\n" }.joined())
            XCTAssertEqual(c.store.readPage(c.task)?.blocks.map(\.strippingRaw), lines, "the lines are not read as they were meant")
            let pages = all(c.store).filter { $0.key.hasPrefix("pages/") }
            try? go(c)
            XCTAssertEqual(all(c.store).filter { $0.key.hasPrefix("pages/") }, pages, what)
        }
    }

    /// The pages of moved lines are filed under where they went, and this one is not.
    func testMovingItsTaskWithinTheWorkspaceLeavesTheOtherPageAlone() throws {
        let c = try misfiled(), to = try list(c.writer, "To"), before = try Data(contentsOf: c.store.pageFile(c.mine))
        try c.writer.moveTask(c.task, toList: to)
        XCTAssertEqual(words(c.store, to), ["task"])
        XCTAssertEqual(words(c.store, c.list), [])
        XCTAssertEqual(try Data(contentsOf: c.store.pageFile(c.mine)), before)
    }

    func testDeletingItsTaskLeavesWhatTheOtherPageHolds() throws {
        let c = try misfiled()
        _ = try c.writer.addBlock(to: c.other, type: NodeType.paragraph, text: "a note")
        try misfile(c.store, c.task, as: c.mine, holding: "- [ ] private ^\(c.other)\n")
        try c.writer.removeLines([c.task])
        XCTAssertEqual(words(c.store, c.mine), ["private", "second"])
        XCTAssertEqual(words(c.store, c.other), ["a note"])
    }

    /// A page with no `id:` at all was cut off or written by hand. It is the page its file is, and a
    /// line added to it goes there.
    func testAPageWithNoIdIsTheOneItsFileNames() throws {
        let c = try misfiled()
        try AtomicFile.write(Data("- [ ] bare ^b1\n".utf8), to: c.store.pageFile(c.task))
        _ = try c.writer.addBlock(to: c.task, type: NodeType.task, text: "added")
        XCTAssertEqual(words(c.store, c.task), ["bare", "added"])
        XCTAssertEqual(words(c.store, c.mine), ["private", "second"])
    }

    // MARK: to another workspace

    /// What the Android agent found: the copied page was written to the file its `id:` names there.
    func testAPageThatSaysItIsAPageOfTheOtherWorkspaceIsNotMovedThere() throws {
        for several in [false, true] {
            for deeper in [false, true] {
                let from = store(), to = store("shared"), source = writer(from), destination = writer(to)
                let l = try list(source), t = try task(source, l, "task"), child = try task(source, t, "child")
                let target = try list(destination, "Theirs"), mine = try list(destination, "Mine")
                _ = try task(destination, mine, "private")
                try misfile(from, deeper ? child : t, as: mine)
                let here = all(from), there = all(to)
                XCTAssertThrowsError(try several ? _ = WorkspaceMove.moveLines([t], to: target, from: source, to: destination)
                                                 : WorkspaceMove.move(nodeId: t, toList: target, from: source, to: destination)) {
                    XCTAssertTrue($0 is WorkspaceMove.Refused, "\($0)")
                }
                XCTAssertEqual(all(to), there, "\(several) \(deeper)")
                XCTAssertEqual(all(from), here, "\(several) \(deeper)")
            }
        }
    }

    /// And the list it is going to may be the one that is not itself.
    func testALineIsNotMovedOntoAPageOfTheOtherWorkspaceThatSaysItIsAnother() throws {
        for several in [false, true] {
            let from = store(), source = writer(from), l = try list(source), t = try task(source, l, "task")
            let c = try misfiled(), here = all(from), there = all(c.store)
            let to = WorkspaceStore(root: c.store.root, id: "shared"), destination = writer(to)
            XCTAssertThrowsError(try several ? _ = WorkspaceMove.moveLines([t], to: c.task, from: source, to: destination)
                                             : WorkspaceMove.move(nodeId: t, toList: c.task, from: source, to: destination))
            XCTAssertEqual(all(from), here)
            XCTAssertEqual(all(to), there)
        }
    }

    /// The line at the same number on the page it names would have gone instead.
    func testALineOnItDoesNotSendAnotherToTheOtherWorkspace() throws {
        let c = try misfiled(), to = store("shared"), destination = writer(to), target = try list(destination, "Theirs")
        let here = all(c.store), there = all(to)
        XCTAssertThrowsError(try WorkspaceMove.move(nodeId: "in1", toList: target, from: c.writer, to: destination))
        XCTAssertEqual(all(c.store), here)
        XCTAssertEqual(all(to), there)
    }
}
