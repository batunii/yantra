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
}
