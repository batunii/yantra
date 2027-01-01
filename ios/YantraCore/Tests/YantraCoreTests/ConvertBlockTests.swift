import XCTest
@testable import YantraCore

/// The type chips on a page: `WorkspaceWriter.convertBlock` (`WorkspaceWriter.kt:868-917`) and the
/// cases `NodePageScreen.kt:1360-1377` settles before calling it.
///
/// A task's page is found by the `^id` on its line, so a conversion that mints a new id or drops the
/// line leaves everything written on that page reachable by nobody.
final class ConvertBlockTests: XCTestCase {
    var dir: URL!
    var store: WorkspaceStore!
    var writer: WorkspaceWriter!
    var list: String!

    override func setUpWithError() throws {
        dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("yantra-convert-\(UUID().uuidString)")
        store = WorkspaceStore(root: dir, id: "shared"); store.scaffold(name: "W", now: 0)
        writer = WorkspaceWriter(store: store, device: "test")
        list = try writer.createTopLevel(type: NodeType.list, title: "L")
    }
    override func tearDownWithError() throws { try? FileManager.default.removeItem(at: dir) }

    private func put(_ lines: String...) throws {
        try writer.editPage(list) { var p = $0; p.blocks = lines.map(PageCodec.decodeBlock); return p }
    }
    /// The list page's lines as the file holds them, frontmatter and blank separators aside.
    private func body() -> [String] {
        let text = String(decoding: try! Data(contentsOf: store.pageFile(list)), as: UTF8.self)
        return text.components(separatedBy: "---\n").last!.split(separator: "\n").map(String.init)
    }
    private func hasPage(_ id: String) -> Bool { store.readPage(id) != nil }

    func testATaskConvertedToATaskIsStillTheSameTask() throws {
        try put("- [~] Call the bank ^t1 due:2026-10-01 !High")
        _ = try writer.addBlock(to: "t1", type: NodeType.paragraph, text: "Ask about the fee")
        let id = try writer.convertBlock(pageId: list, index: 0, to: NodeType.task, text: "Call the bank")
        XCTAssertEqual(id, "t1")
        XCTAssertEqual(body(), ["- [~] Call the bank ^t1 due:2026-10-01 !High"])
        XCTAssertEqual(store.readPage("t1")?.blocks.first?.text, "Ask about the fee")
    }

    func testWhatWasTypedIsKeptWhenTheKindDoesNotChange() throws {
        try put("- [ ] Call ^t1 due:2026-10-01")
        _ = try writer.convertBlock(pageId: list, index: 0, to: NodeType.task, text: "Call the bank")
        XCTAssertEqual(body(), ["- [ ] Call the bank ^t1 due:2026-10-01"])
    }

    func testATaskWithSomethingOnItsPageStaysATask() throws {
        try put("- [ ] Plan ^t1")
        _ = try writer.addBlock(to: "t1", type: NodeType.paragraph, text: "Notes")
        let id = try writer.convertBlock(pageId: list, index: 0, to: NodeType.bullet, text: "Plan it")
        XCTAssertEqual(id, "t1")
        XCTAssertEqual(body(), ["- [ ] Plan it ^t1"], "what was typed is kept; the kind is not changed")
        XCTAssertTrue(hasPage("t1"))
    }

    func testATaskWithAnEmptyPageConvertsAndTakesThePageWithIt() throws {
        try put("- [ ] Plan ^t1 !Low")
        _ = try writer.addBlock(to: "t1", type: NodeType.paragraph, text: "x")
        try writer.removeBlock(pageId: "t1", index: 0)
        XCTAssertTrue(hasPage("t1"))
        let id = try writer.convertBlock(pageId: list, index: 0, to: NodeType.heading)
        XCTAssertEqual(id, WorkspaceIndex.blockId(pageId: list, index: 0))
        XCTAssertEqual(body(), ["# Plan"])
        XCTAssertFalse(hasPage("t1"))
    }

    func testALineThatBecomesATaskIsGivenAnIdAndSaysWhoAddedIt() throws {
        writer.author = { "sai" }
        try put("» - Buy milk")
        let id = try writer.convertBlock(pageId: list, index: 0, to: NodeType.task, text: "Buy oat milk")
        XCTAssertNotNil(id.flatMap(UUID.init(uuidString:)))
        XCTAssertEqual(body(), ["» - [ ] Buy oat milk ^\(id ?? "") by:sai"])
    }

    /// An event has a time no line of text can hold: the chip adds a line below it instead.
    func testAnEventIsNotConverted() throws {
        try put("@ 2026-09-11T14:00/PT1H Standup ^e1")
        let id = try writer.convertBlock(pageId: list, index: 0, to: NodeType.bullet, text: "Stand-up")
        XCTAssertEqual(body(), ["@ 2026-09-11T14:00/PT1H Stand-up ^e1", "- "])
        XCTAssertEqual(id, WorkspaceIndex.blockId(pageId: list, index: 1))
    }

    func testADrawingIsLeftAlone() throws {
        try put("![[ink:i1]]")
        _ = try writer.convertBlock(pageId: list, index: 0, to: NodeType.paragraph, text: "")
        XCTAssertEqual(body(), ["![[ink:i1]]"])
    }

    func testThereIsNothingToConvertPastTheEnd() throws {
        try put("- a")
        XCTAssertNil(try writer.convertBlock(pageId: list, index: 3, to: NodeType.task))
        XCTAssertEqual(body(), ["- a"])
    }

    // MARK: a line held open while a sync moves the page

    private func open(_ i: Int) -> LineRef { LineRef(store.readPage(list)!.blocks[i], at: i) }
    /// What a sync from another device does: a line lands above the ones here.
    private func arrives(_ line: String) throws {
        try writer.editPage(list) { var p = $0; p.blocks.insert(PageCodec.decodeBlock(line), at: 0); return p }
    }

    func testTypedWordsFollowTheirLineAndNeverLandOnAnother() throws {
        try put("- [ ] First ^t1", "- [ ] Second ^t2", "- milk")
        let task = open(1), bullet = open(2)
        try arrives("- [ ] From the phone ^t3")
        XCTAssertTrue(try writer.editBlockText(pageId: list, line: task, text: "Second, edited"))
        XCTAssertTrue(try writer.editBlockText(pageId: list, line: bullet, text: "oat milk"))
        XCTAssertEqual(body(), ["- [ ] From the phone ^t3", "- [ ] First ^t1", "- [ ] Second, edited ^t2", "- oat milk"])
    }

    func testAConvertFindsItsLineAndLeavesTheTaskNowInItsPlaceAlone() throws {
        try put("- [ ] Has notes ^t1", "plain")
        _ = try writer.addBlock(to: "t1", type: NodeType.paragraph, text: "keep")
        let held = open(1)
        try arrives("- new above")
        let now = try writer.convertBlock(pageId: list, line: held, to: NodeType.bullet, text: "plain words")
        XCTAssertEqual(now, LineRef(.bullet("plain words"), at: 2))
        XCTAssertEqual(body(), ["- new above", "- [ ] Has notes ^t1", "- plain words"])
        XCTAssertEqual(store.readPage("t1")?.blocks.first?.text, "keep")
    }

    func testNothingIsWrittenWhenTheLineHasChanged() throws {
        try put("alpha", "- [ ] Second ^t2")
        _ = try writer.addBlock(to: "t2", type: NodeType.paragraph, text: "keep")
        let held = open(0)
        try writer.editBlockText(pageId: list, index: 0, text: "alpha, changed elsewhere")
        let before = body()
        XCTAssertNil(try writer.convertBlock(pageId: list, line: held, to: NodeType.bullet, text: "mine"))
        XCTAssertFalse(try writer.editBlockText(pageId: list, line: held, text: "mine"))
        XCTAssertFalse(try writer.indentBlock(pageId: list, line: held, by: 1))
        XCTAssertFalse(try writer.removeBlock(pageId: list, line: held))
        XCTAssertEqual(body(), before)
        XCTAssertTrue(hasPage("t2"))
    }

    func testWordsWhoseLineHasGoneAreKeptAsANoteWhereItWas() throws {
        try put("one", "- two", "three")
        let held = open(1)
        try writer.removeBlock(pageId: list, index: 1)
        XCTAssertFalse(try writer.commitLine(pageId: list, line: held, text: "two and a half"))
        XCTAssertEqual(store.readPage(list)?.blocks.compactMap(\.text), ["one", "two and a half", "three"])
        // Nothing typed, nothing added.
        XCTAssertFalse(try writer.commitLine(pageId: list, line: held, text: "two"))
        XCTAssertEqual(store.readPage(list)?.blocks.count, 3)
    }

    /// Closing a line can move it or put a note above it, so what goes under it is placed by where it
    /// is afterwards and not by where it was opened (fable-ios-port F2).
    func testClosingALineSaysWhereItsWordsAreNow() throws {
        try put("one", "- two", "three")
        let held = open(1)
        XCTAssertEqual(try writer.closeLine(pageId: list, line: held, text: "two, typed"), .saved(at: 1))
        // A line arrives above it.
        let again = open(1)
        try arrives("new above")
        XCTAssertEqual(try writer.closeLine(pageId: list, line: again, text: "two again"), .saved(at: 2))
        XCTAssertEqual(store.readPage(list)?.blocks.compactMap(\.text), ["new above", "one", "two again", "three"])
        // Taken away meanwhile: what was typed is a note, and that is where it is.
        let gone = open(2)
        try writer.removeBlock(pageId: list, index: 2)
        XCTAssertEqual(try writer.closeLine(pageId: list, line: gone, text: "kept"), .kept(at: 2))
        XCTAssertEqual(store.readPage(list)?.blocks.compactMap(\.text), ["new above", "one", "kept", "three"])
        XCTAssertEqual(try writer.closeLine(pageId: list, line: gone, text: gone.text), .gone)
        // Opened far down a page that is short now.
        XCTAssertEqual(try writer.closeLine(pageId: list, line: LineRef(.bullet("last"), at: 40), text: "last, edited"), .kept(at: 4))
        XCTAssertEqual(store.readPage(list)?.blocks.last?.text, "last, edited")
    }

    func testALineLeftAsItWasKeepsATitleChangedElsewhere() throws {
        try put("- [ ] Old name ^t1")
        let held = open(0)
        try writer.setTitle("t1", "New name")
        XCTAssertTrue(try writer.commitLine(pageId: list, line: held, text: "Old name"))
        XCTAssertEqual(body(), ["- [ ] New name ^t1"])
    }

    func testDeletingFollowsTheTaskByItsId() throws {
        try put("- [ ] First ^t1", "- [ ] Second ^t2")
        let held = open(0)
        try arrives("- [ ] Above ^t3")
        XCTAssertTrue(try writer.removeBlock(pageId: list, line: held))
        XCTAssertEqual(body(), ["- [ ] Above ^t3", "- [ ] Second ^t2"])
    }

    func testOfTwoLinesThatReadAlikeTheNearestIsTheOne() {
        let line = LineRef(.bullet(""), at: 2)
        XCTAssertEqual(line.find(in: [.bullet(""), .prose("x"), .prose("y"), .bullet("")]), 3)
        XCTAssertNil(line.find(in: [.prose("")]))
    }

    /// A label put on the line while it is open survives the words being saved after it.
    func testSavingTheWordsKeepsALabelAddedWhileTheLineWasOpen() throws {
        try put("- [ ] Call #wo ^t1")
        let held = open(0)
        try writer.editTask("t1") { var t = $0; t.labels = ["work"]; return t }
        XCTAssertTrue(try writer.commitLine(pageId: list, line: held, text: "Call Bob"))
        XCTAssertEqual(body(), ["- [ ] Call Bob ^t1 #work"])
    }

    /// The page's view opens a line the moment it is made, while it is still empty, and closes one it
    /// cannot find. So every kind of empty line has to be found again as it was read back.
    func testAFreshEmptyLineOfEveryKindIsFoundAndSaved() throws {
        for type in [NodeType.paragraph, NodeType.task, NodeType.heading, NodeType.bullet, NodeType.numbered] {
            try put("before")
            _ = try writer.addBlock(to: list, type: type, text: "")
            let blocks = store.readPage(list)!.blocks
            XCTAssertEqual(blocks.count, 2, type)
            let held = LineRef(blocks[1], at: 1)
            XCTAssertEqual(held.find(in: store.readPage(list)!.blocks), 1, type)
            XCTAssertTrue(try writer.commitLine(pageId: list, line: held, text: "words"), type)
            XCTAssertEqual(store.readPage(list)?.blocks.map(\.nodeType), [NodeType.paragraph, type])
            XCTAssertEqual(store.readPage(list)?.blocks.last?.text, "words", type)
        }
    }
}
