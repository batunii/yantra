import XCTest
@testable import YantraCore

/// Faults a review of the iPhone screens found whose answer lives in the core.

/// F8: with a shared repository linked, which Inbox a new event or task lands in.
final class LocalInboxTests: ReviewFixCase {
    func testTheLocalInboxIsTheInboxWhateverOrderTheWorkspacesAreReadIn() throws {
        let local = store(), shared = store("shared")
        WorkspaceSeeder.seed(local)
        WorkspaceSeeder.seed(shared)
        for order in [[local, shared], [shared, local]] {
            let ix = WorkspaceIndex.read(order)
            let inboxes = ix.nodes.values.filter { $0.systemKey == SystemKey.inbox }
            XCTAssertEqual(inboxes.count, 2, "each workspace has an Inbox of its own")
            XCTAssertEqual(ix.node(systemKey: SystemKey.inbox)?.workspaceId, "",
                           "a private capture must never be filed in the shared repository")
        }
    }

    func testWithNoLocalInboxTheAnswerIsTheSameEveryTime() throws {
        let a = store("a"), b = store("b")
        WorkspaceSeeder.seed(a)
        WorkspaceSeeder.seed(b)
        let first = WorkspaceIndex.read([a, b]).node(systemKey: SystemKey.inbox)
        for _ in 0..<5 {
            XCTAssertEqual(WorkspaceIndex.read([b, a]).node(systemKey: SystemKey.inbox)?.id, first?.id)
        }
        XCTAssertEqual(first?.workspaceId, "a")
    }
}

/// F9: a line break inside a one-line record.
final class OneLineTests: ReviewFixCase {
    func testEveryBreakBecomesOneSpaceSoOffsetsHold() {
        XCTAssertEqual(OneLine.spaces("a\nb\r\nc\u{2028}d"), "a b  c d")
        XCTAssertEqual(OneLine.spaces("a\nb").utf16.count, "a\nb".utf16.count)
        XCTAssertEqual(OneLine.spaces("plain"), "plain")
        XCTAssertFalse(OneLine.hasBreak("no break here"))
        XCTAssertTrue(OneLine.hasBreak("one\u{2029}two"))
    }

    func testTheWriterNeverPutsABreakInALine() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        let t = try task(w, l, "pasted\ntwo lines")
        _ = try w.addBlock(to: l, type: NodeType.paragraph, text: "a\nnote")
        let blocks = s.readPage(l)?.blocks ?? []
        XCTAssertEqual(blocks.count, 2, "two lines, not three")
        XCTAssertEqual(words(s, l), ["pasted two lines", "a note"])

        // Committing an open line, setting a title, renaming a page.
        XCTAssertTrue(try w.commitLine(pageId: l, line: LineRef(blocks[1], at: 1), text: "typed\nmid-line"))
        try w.setTitle(t, "a\r\ntitle")
        try w.renamePage(l, "List\nname")
        XCTAssertEqual(words(s, l), ["a  title", "typed mid-line"])
        XCTAssertEqual(s.readPage(l)?.title, "List name")
        // Read back from the file, still two lines.
        XCTAssertEqual(WorkspaceIndex.read(s).children(of: l).count, 2)
    }
}

/// F11: a task line written by hand, with no `^id`, could not be ticked.
final class IdlessTaskTests: ReviewFixCase {
    func testAHandWrittenTaskTicksByItsPlace() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.editPage(l) { var p = $0; p.blocks = [.prose("note"), .task(TaskRef(id: "", title: "by hand"))]; return p }
        let node = try XCTUnwrap(WorkspaceIndex.read(s).children(of: l).first { $0.type == NodeType.task })
        XCTAssertEqual(node.id, WorkspaceIndex.blockId(pageId: l, index: 1), "known by its place")

        try w.setDone(node.id, true)
        guard case let .task(t) = s.readPage(l)?.blocks[1] else { return XCTFail("still a task") }
        XCTAssertEqual(t.status, .done)
        XCTAssertEqual(t.title, "by hand")
    }

    func testAPlaceThatNoLongerHoldsAnIdlessTaskIsNotWrittenTo() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.editPage(l) { var p = $0; p.blocks = [.prose("note"), .task(TaskRef(id: "real", title: "has an id"))]; return p }
        XCTAssertThrowsError(try w.setDone(WorkspaceIndex.blockId(pageId: l, index: 0), true), "a note is not a task")
        XCTAssertThrowsError(try w.setDone(WorkspaceIndex.blockId(pageId: l, index: 1), true), "a line with an id goes by its id")
        XCTAssertNil(w.locate(taskId: ""), "an empty id names nothing")
        guard case let .task(t) = s.readPage(l)?.blocks[1] else { return XCTFail() }
        XCTAssertEqual(t.status, .open)
    }

    func testOnlyThatOneIdlessLineChanges() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.editPage(l) { var p = $0; p.blocks = [.task(TaskRef(id: "", title: "one")), .task(TaskRef(id: "", title: "two"))]; return p }
        try w.setDone(WorkspaceIndex.blockId(pageId: l, index: 1), true)
        let states = (s.readPage(l)?.blocks ?? []).compactMap { b -> TaskStatus? in if case let .task(t) = b { return t.status }; return nil }
        XCTAssertEqual(states, [.open, .done])
    }
}

/// F30: Android deletes a group and keeps its lists.
final class DeleteGroupTests: ReviewFixCase {
    func testDeletingAGroupPutsItsListsBackAtTheTop() throws {
        let s = store(), w = writer(s)
        let g = try w.createTopLevel(type: NodeType.group, title: "Group")
        let l = try list(w, "Filed")
        try w.editPage(l) { var p = $0; p.parent = g; return p }
        let t = try task(w, l, "kept")

        try w.deleteGroup(g)
        XCTAssertNil(s.readPage(g), "the group is gone")
        XCTAssertNotNil(s.readPage(l), "its list is not")
        XCTAssertNil(s.readPage(l)?.parent, "and sits at the top level")
        XCTAssertNotNil(w.locate(taskId: t), "with its tasks")
    }

    func testDeleteGroupLeavesAListAlone() throws {
        let s = store(), w = writer(s)
        let l = try list(w)
        try w.deleteGroup(l)
        XCTAssertNotNil(s.readPage(l), "only a group is deleted this way")
    }
}
