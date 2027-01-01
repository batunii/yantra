import XCTest
@testable import YantraCore

/// Return, Backspace and the empty lines they leave, as on Android.
final class PageLinesTests: XCTestCase {

    private var dir: URL!
    private var store: WorkspaceStore!
    private var writer: WorkspaceWriter!
    private var page = ""

    override func setUpWithError() throws {
        dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("lines-\(UUID())")
        store = WorkspaceStore(root: dir)
        store.scaffold(name: "T", now: 0)
        writer = WorkspaceWriter(store: store, device: "d")
        page = try writer.createTopLevel(type: NodeType.list, title: "L")
    }
    override func tearDown() { try? FileManager.default.removeItem(at: dir) }

    private func put(_ blocks: Block...) throws {
        try writer.editPage(page, change: .structural) { var p = $0; p.blocks = blocks; return p }
    }
    private var blocks: [Block] { store.readPage(page)!.blocks }
    private func said() -> [String] { blocks.map { "\($0.nodeType):\($0.indent):\($0.text ?? "")" } }
    private func task(_ id: String, _ title: String = "", _ status: TaskStatus = .open, indent: Int = 0) -> Block {
        .task(TaskRef(id: id, title: title, status: status, indent: indent))
    }

    // MARK: Return

    /// At the end, in the middle and at the start of a line with words on it: always a line below,
    /// of the same kind, and a note under a heading.
    func testReturnMakesALineOfTheSameKindBelow() {
        for type in [NodeType.task, NodeType.paragraph, NodeType.bullet, NodeType.numbered] {
            for (before, after) in [("milk", ""), ("milk", "eggs"), ("", "milk"), ("milk", "  ")] {
                XCTAssertEqual(PageLines.afterReturn(type: type, before: before, after: after), .newLine(type), "\(type) \(before)|\(after)")
            }
        }
        XCTAssertEqual(PageLines.afterReturn(type: NodeType.heading, before: "Shop", after: ""), .newLine(NodeType.paragraph))
    }

    func testReturnOnAnEmptyLineLeavesAListAndElsewhereDoesNothing() {
        for (before, after) in [("", ""), ("  ", ""), ("", " ")] {
            XCTAssertEqual(PageLines.afterReturn(type: NodeType.bullet, before: before, after: after), .leaveList)
            XCTAssertEqual(PageLines.afterReturn(type: NodeType.numbered, before: before, after: after), .leaveList)
            for type in [NodeType.task, NodeType.paragraph, NodeType.heading] {
                XCTAssertEqual(PageLines.afterReturn(type: type, before: before, after: after), .nothing, type)
            }
        }
    }

    /// The writes Return makes: the new line is there when the page is read back, empty, at the depth
    /// of the line above it, and a list goes on counting over it.
    func testAnEmptyLineIsKeptOnThePageAtItsDepth() throws {
        for type in [NodeType.task, NodeType.paragraph, NodeType.bullet, NodeType.numbered, NodeType.heading] {
            try put(.prose("top"), .bullet("milk", indent: 1), .prose("end"))
            _ = try writer.addBlock(to: page, type: type, text: "", afterIndex: 1, indent: 1)
            XCTAssertEqual(said(), ["paragraph:0:top", "bullet:1:milk", "\(type):1:", "paragraph:0:end"])
            _ = try writer.addBlock(to: page, type: type, text: "", afterIndex: 3, indent: 0)
            XCTAssertEqual(said().last, "\(type):0:", "an empty line at the end was not read back")
        }
    }

    /// Leaving the list keeps the line's place and depth.
    func testLeavingAListMakesANoteOfTheLine() throws {
        try put(.numbered("milk", indent: 1), .numbered("", indent: 1), .numbered("tea", indent: 1))
        let held = LineRef(blocks[1], at: 1)
        XCTAssertNotNil(try writer.convertBlock(pageId: page, line: held, to: NodeType.paragraph, text: ""))
        XCTAssertEqual(said(), ["numbered:1:milk", "paragraph:1:", "numbered:1:tea"])
    }

    // MARK: Backspace

    func testBackspaceOnAnEmptyLineGoesToTheOneAbove() {
        let lines: [Block] = [.prose("one"), .bullet(""), task("t"), .image(uri: "p"), .prose("")]
        func back(_ i: Int, pages: Set<String> = []) -> Int? { PageLines.mergesBack(at: i, in: lines, hasPage: pages.contains) }
        XCTAssertEqual(back(1), 0)
        XCTAssertEqual(back(2), 1)
        XCTAssertNil(back(2, pages: ["t"]), "a task's page would go with it")
        XCTAssertNil(back(4), "a picture holds no caret")
        XCTAssertNil(back(0))
        XCTAssertNil(back(9))
    }

    // MARK: empty lines left behind

    func testATapUnderThePageUsesTheEmptyLastLine() {
        XCTAssertEqual(PageLines.emptyTail(of: [.prose("a"), .bullet(" ")]), 1)
        XCTAssertNil(PageLines.emptyTail(of: [.prose(""), .prose("a")]))
        XCTAssertNil(PageLines.emptyTail(of: [.prose("a"), .ink(id: "i")]))
        XCTAssertNil(PageLines.emptyTail(of: []))
    }

    /// Empty lines at the end go. One in the middle is a space somebody made, unless it is a task.
    func testOnlyTrailingEmptyLinesAndUnnamedTasksAreLitter() {
        func litter(_ b: [Block], pages: Set<String> = []) -> [Int] { PageLines.litter(in: b, hasPage: pages.contains) }
        XCTAssertEqual(litter([.prose("a"), .prose(""), .bullet("b"), .numbered(""), .heading(" ")]), [3, 4])
        XCTAssertEqual(litter([.prose("a"), task("t"), .prose("b")]), [1])
        XCTAssertEqual(litter([.prose(""), .prose("")]), [0, 1])
        XCTAssertEqual(litter([.prose("a"), .prose(""), .image(uri: "p")]), [], "a picture ends the page")
        // Finished, or with things on its page, it is not nothing, whatever its title says. It also
        // ends the run of empty lines above it.
        XCTAssertEqual(litter([.prose(""), task("t", "", .done), .prose("")]), [2])
        XCTAssertEqual(litter([.prose(""), task("t"), .prose("")], pages: ["t"]), [2])
        XCTAssertEqual(litter([]), [])
    }

    func testLeavingAPageTakesItsLitter() throws {
        try put(.prose("a"), task("t1"), .prose(""), .bullet("b"), .bullet(""), task("t2"))
        XCTAssertEqual(try writer.removeLitter(pageId: page), 3)
        XCTAssertEqual(said(), ["paragraph:0:a", "paragraph:0:", "bullet:0:b"])
        // Nothing to take, nothing written.
        let file = try Data(contentsOf: store.pageFile(page))
        XCTAssertEqual(try writer.removeLitter(pageId: page), 0)
        XCTAssertEqual(try Data(contentsOf: store.pageFile(page)), file)
        XCTAssertEqual(try writer.removeLitter(pageId: "no-such-page"), 0)
    }

    func testAnUnnamedTaskWithNotesIsKept() throws {
        try put(task("t1"))
        _ = try writer.addBlock(to: "t1", type: NodeType.paragraph, text: "keep")
        XCTAssertEqual(try writer.removeLitter(pageId: page), 0)
        XCTAssertEqual(store.readPage("t1")?.blocks.first?.text, "keep")
        // One just made, left by opening it, is there to be written on.
        try put(task("t2"), .prose(""))
        XCTAssertEqual(try writer.removeLitter(pageId: page, opening: "t2"), 1)
        XCTAssertEqual(said(), ["task:0:"])
        XCTAssertEqual(try writer.removeLitter(pageId: page), 1)
    }

    /// Lines that were under an unnamed task come back to a depth they can have, as Android's
    /// `normalizeIndents` does; lines that lost nothing are left as they are.
    func testLinesUnderATakenTaskAreNotLeftHanging() throws {
        try put(.bullet("own", indent: 2), .prose("a"), task("t1"), .bullet("b", indent: 1), .bullet("c", indent: 2), .prose("d"), .bullet("far", indent: 3))
        XCTAssertEqual(try writer.removeLitter(pageId: page), 1)
        XCTAssertEqual(blocks.map(\.indent), [2, 0, 1, 2, 0, 3])
        try put(task("t1"), .bullet("b", indent: 1), .bullet("c", indent: 2), .prose("d"))
        XCTAssertEqual(try writer.removeLitter(pageId: page), 1)
        XCTAssertEqual(blocks.map(\.indent), [0, 1, 0])
    }
}
