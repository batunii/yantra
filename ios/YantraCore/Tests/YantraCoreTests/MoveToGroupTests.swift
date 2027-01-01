import XCTest
@testable import YantraCore

/// H5: "Move to group…", and what a list in a group looks like in the files.
///
/// Android files a list in a group twice: `parent:` on the list's page, and a task line with the list's
/// id on the group's page (`WorkspaceWriter.reparent`). The line names the list while it is there.
final class MoveToGroupTests: NothingLostCase {
    private func group(_ w: WorkspaceWriter, _ title: String = "Home") throws -> String {
        try w.createTopLevel(type: NodeType.group, title: title)
    }
    private func filed(_ s: WorkspaceStore, _ id: String) -> [TaskRef] {
        (s.readPage(id)?.blocks ?? []).compactMap { if case let .task(t) = $0 { return t }; return nil }
    }
    private func node(_ s: WorkspaceStore, _ id: String) -> Node? { WorkspaceIndex.read(s).nodes[id] }

    func testAListGoesIntoAGroupWithItsNameAndItsTasks() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work"), t = try task(w, l, "kept")
        try w.moveToGroup(l, g)
        XCTAssertEqual(s.readPage(l)?.parent, g)
        XCTAssertEqual(s.readPage(l)?.title, "Work")
        XCTAssertEqual(filed(s, g).map(\.id), [l], "the line Android looks for")
        XCTAssertEqual(filed(s, g).map(\.title), ["Work"], "a blank one there takes the name off on Android")
        XCTAssertEqual(w.locate(taskId: t)?.0, l)
        let n = try XCTUnwrap(node(s, l))
        XCTAssertEqual(n.type, NodeType.list, "a list, not a task called Work")
        XCTAssertEqual(n.parentId, g)
        XCTAssertEqual(n.title, "Work")
    }

    func testFromOneGroupToAnotherAndBackToTheTop() throws {
        let s = store(), w = writer(s), a = try group(w, "A"), b = try group(w, "B"), l = try list(w, "Work")
        try w.moveToGroup(l, a)
        try w.moveToGroup(l, b)
        XCTAssertEqual(filed(s, a), [])
        XCTAssertEqual(filed(s, b).map(\.id), [l])
        XCTAssertEqual(node(s, l)?.parentId, b)
        try w.moveToGroup(l, nil)
        XCTAssertEqual(filed(s, b), [])
        XCTAssertNil(s.readPage(l)?.parent)
        XCTAssertEqual(node(s, l)?.title, "Work")
    }

    func testWhereItIsAlreadyIsNotAWrite() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w)
        try w.moveToGroup(l, g)
        let here = s.readPage(g), page = s.readPage(l)
        try w.moveToGroup(l, g)
        XCTAssertEqual(s.readPage(g), here)
        XCTAssertEqual(s.readPage(l), page)
    }

    func testAViewCanBeFiledToo() throws {
        let s = store(), w = writer(s), g = try group(w)
        let v = try w.createTopLevel(type: NodeType.smartList, title: "Soon")
        try w.moveToGroup(v, g)
        XCTAssertEqual(node(s, v)?.type, NodeType.smartList)
        XCTAssertEqual(node(s, v)?.parentId, g)
    }

    /// Android offers only the groups of the list's own workspace, and no page but a list or a view.
    func testOnlyAListAndOnlyIntoAGroupThatIsHere() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w), other = try list(w, "Other")
        XCTAssertThrowsError(try w.moveToGroup(l, "in-another-workspace"))
        XCTAssertThrowsError(try w.moveToGroup(l, other), "a list is not a group")
        XCTAssertThrowsError(try w.moveToGroup(g, try group(w, "Two")), "nor does a group go in one")
        XCTAssertThrowsError(try w.moveToGroup("nowhere", g))
        XCTAssertNil(s.readPage(l)?.parent)
        XCTAssertEqual(filed(s, other), [])
    }

    /// Words that would be a label or a person anywhere else on a task line.
    func testANameThatLooksLikeALabelIsStillTheName() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Ideas #later @sam")
        try w.moveToGroup(l, g)
        XCTAssertEqual(filed(s, g).map(\.title), ["Ideas #later @sam"])
        XCTAssertEqual(filed(s, g).first?.labels, [])
        XCTAssertEqual(node(s, l)?.title, "Ideas #later @sam")
    }

    /// What Android writes: no name on the line. The list keeps the one on its page.
    func testABlankLineFromAndroidDoesNotTakeTheNameOrTheLookAway() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try w.setPageColor(l, "Teal"); try w.setPageIcon(l, "🌱")
        try w.editPage(g) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: ""))]; return p }
        try w.editPage(l) { var p = $0; p.parent = g; return p }
        let n = try XCTUnwrap(node(s, l))
        XCTAssertEqual(n.type, NodeType.list)
        XCTAssertEqual(n.title, "Work")
        XCTAssertEqual(n.color, "Teal")
        XCTAssertEqual(n.icon, "🌱")
    }

    /// And a list filed by `parent:` alone, as this app's own pages have been.
    func testAListWithNoLineKeepsItsLook() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try w.setPageColor(l, "Teal"); try w.setPinned(l, true)
        try w.editPage(l) { var p = $0; p.parent = g; return p }
        XCTAssertEqual(node(s, l)?.color, "Teal")
        XCTAssertEqual(node(s, l)?.pinned, true)
    }

    /// Android renames a list in a group by its line alone. That name is the one in force.
    func testANameGivenOnAndroidGoesWithTheList() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try w.moveToGroup(l, g)
        try w.editPage(g) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: "Office"))]; return p }
        XCTAssertEqual(node(s, l)?.title, "Office")
        try w.moveToGroup(l, nil)
        XCTAssertEqual(s.readPage(l)?.title, "Office")
    }

    func testRenamingAListInAGroupRenamesItsLine() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try w.moveToGroup(l, g)
        try w.renamePage(l, "Office")
        XCTAssertEqual(filed(s, g).map(\.title), ["Office"])
        XCTAssertEqual(node(s, l)?.title, "Office")
        try w.renamePage(l, "Office #1")
        XCTAssertEqual(node(s, l)?.title, "Office #1")
    }

    func testDeletingAListInAGroupTakesItsLine() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try w.moveToGroup(l, g)
        try w.deletePage(l)
        XCTAssertEqual(filed(s, g), [], "left there it reads as a task called Work")
        XCTAssertNotNil(s.readPage(g))
    }

    /// A merge keeps a line on a group the list has left. Hidden while the list is there, it would be a task
    /// called Work once it is not. Every other line stays, and so does one on a page that is no group.
    func testDeletingAListTakesItsLineOffEveryGroup() throws {
        let s = store(), w = writer(s), a = try group(w, "A"), b = try group(w, "B"), l = try list(w, "Work"), other = try list(w, "Other")
        try w.moveToGroup(l, b)
        let task = TaskRef(id: "real", title: "a task of its own")
        try w.editPage(a) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: "Work")), .task(task)]; return p }
        try w.editPage(other) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: "somebody's words"))]; return p }
        try w.deletePage(l)
        XCTAssertEqual(filed(s, a).map(\.id), ["real"])
        XCTAssertEqual(filed(s, b), [])
        XCTAssertEqual(filed(s, other).map(\.title), ["somebody's words"])
        XCTAssertEqual(node(s, l)?.parentId, other)
    }

    func testAMoveTidiesAGroupTheListLeftLongAgo() throws {
        let s = store(), w = writer(s), a = try group(w, "A"), b = try group(w, "B"), l = try list(w, "Work")
        try w.editPage(a) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: "Old"))]; return p }
        try w.moveToGroup(l, b)
        XCTAssertEqual(filed(s, a), [])
        XCTAssertEqual(filed(s, b).map(\.title), ["Work"])
    }

    /// The name that is read is the one that is written first, so what could not be finished is not lost
    /// when the list moves on.
    func testARenameThatStopsHalfWayIsNotTakenBack() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try w.moveToGroup(l, g)
        try failNextWrite(of: s.pageFile(g))
        XCTAssertThrowsError(try w.renamePage(l, "Office"))
        XCTAssertEqual(s.readPage(l)?.title, "Work", "not half renamed")
        XCTAssertEqual(node(s, l)?.title, "Work")
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.renamePage(l, "Office"))
        try w.moveToGroup(l, nil)
        XCTAssertEqual(s.readPage(l)?.title, "Office")
    }

    /// Android's rule (`Repos.moveToGroup`): another workspace's Inbox is a row like any other, and can be
    /// filed. Only its name and its deletion are refused.
    func testAnInboxCanBeFiledAndStaysTheInbox() throws {
        let s = store(), w = writer(s), g = try group(w), inbox = try w.createTopLevel(type: NodeType.list, title: "Inbox", systemKey: SystemKey.inbox)
        try w.moveToGroup(inbox, g)
        XCTAssertEqual(node(s, inbox)?.systemKey, SystemKey.inbox)
        XCTAssertEqual(node(s, inbox)?.parentId, g)
        XCTAssertEqual(node(s, inbox)?.title, "Inbox")
    }

    func testDeletingTheGroupKeepsTheNameItsLineHeld() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work"), t = try task(w, l, "kept")
        try w.moveToGroup(l, g)
        try w.editPage(g) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: "Office"))]; return p }
        try w.deleteGroup(g)
        XCTAssertNil(s.readPage(g))
        XCTAssertEqual(s.readPage(l)?.title, "Office")
        XCTAssertNil(s.readPage(l)?.parent)
        XCTAssertEqual(w.locate(taskId: t)?.0, l)
    }

    /// An id on a line is only a claim: a list stands by itself wherever somebody wrote its id.
    func testALineElsewhereWithAListsIdDoesNotMoveOrRetypeTheList() throws {
        let s = store(), w = writer(s), l = try list(w, "Work"), other = try list(w, "Other")
        try w.editPage(other) { var p = $0; p.blocks = [.task(TaskRef(id: l, title: "a claim"))]; return p }
        XCTAssertEqual(node(s, l)?.type, NodeType.list)
        XCTAssertEqual(node(s, l)?.title, "Work")
        XCTAssertNil(node(s, l)?.parentId)
    }

    func testAMoveThatCouldNotBeSavedLeavesTheListWhereItWas() throws {
        let s = store(), w = writer(s), g = try group(w), l = try list(w, "Work")
        try failNextWrite(of: s.pageFile(l))
        XCTAssertThrowsError(try w.moveToGroup(l, g))
        XCTAssertNil(s.readPage(l)?.parent)
        XCTAssertNil(node(s, l)?.parentId)
        XCTAssertEqual(node(s, l)?.title, "Work")
    }
}
