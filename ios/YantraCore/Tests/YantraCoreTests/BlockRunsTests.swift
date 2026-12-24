import XCTest
@testable import YantraCore

/// Moving a line moves what is indented under it. `pages/runs.json` is Android's own `BlockRuns` and
/// indent normaliser (`conformance/tools/oracle.sh`); the writer tests follow `moveBlock`
/// (data/workspace/WorkspaceWriter.kt:345-353) and `moveToIndex` (data/repo/Repos.kt:710-723).
final class BlockRunsTests: XCTestCase {

    struct RunCase: Decodable { let page: String; let from, to: Int; let listPage: Bool; let end: Int?; let slot: Int; let moved: String }

    private var dirs: [URL] = []
    override func tearDown() { dirs.forEach { try? FileManager.default.removeItem(at: $0) }; dirs = [] }

    private func workspace() -> (WorkspaceStore, WorkspaceWriter) {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("runs-\(UUID())")
        dirs.append(dir)
        let store = WorkspaceStore(root: dir, id: ""); store.scaffold(name: "T", now: 0)
        return (store, WorkspaceWriter(store: store, device: "d"))
    }

    private func page(_ type: String, _ lines: [String]) throws -> PageDoc {
        try XCTUnwrap(PageCodec.decode("---\nid: p\ntype: \(type)\ntitle: P\n---\n" + lines.map { $0 + "\n" }.joined()))
    }

    private func lines(_ store: WorkspaceStore) -> [String] { store.readPage("p")?.blocks.map { PageCodec.encodeBlock($0) } ?? [] }

    func testRandomDragsAreAndroids() throws {
        let cases = try JSONDecoder().decode([RunCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent("pages/runs.json")))
        XCTAssertEqual(cases.count, 600)
        var wrong: [String] = []
        for (i, c) in cases.enumerated() {
            var doc = try XCTUnwrap(PageCodec.decode(c.page))
            let blocks = doc.blocks
            if blocks.indices.contains(c.from), BlockRuns.end(blocks, c.from) != c.end { wrong.append("\(i) end") }
            let slot = c.listPage ? BlockRuns.slotAmong(blocks, from: c.from, to: c.to, shown: BlockRuns.shownOnListPage) : c.to
            if slot != c.slot { wrong.append("\(i) slot \(slot) vs \(c.slot)") }
            doc.blocks = BlockRuns.normalized(BlockRuns.move(blocks, from: c.from, to: slot))
            if Array(PageCodec.encode(doc).utf8) != Array(c.moved.utf8) { wrong.append("\(i) moved \(c.from)->\(c.to): \(PageCodec.encode(doc).debugDescription) vs \(c.moved.debugDescription)") }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(3))")
    }

    func testAParentCarriesItsChildrenAndTheDepthStaysLegal() throws {
        let (store, writer) = workspace()
        store.writePage(try page(NodeType.task, ["A", "» a1", "» a2", "» » a21", "B", "C"]))
        try writer.moveBlock(pageId: "p", from: 0, to: 5)
        XCTAssertEqual(lines(store), ["B", "C", "A", "» a1", "» a2", "» » a21"])
        // A child moved alone to the top loses the depth it has nothing to hang from.
        try writer.moveBlock(pageId: "p", from: 4, to: 0)
        XCTAssertEqual(lines(store), ["a2", "» a21", "B", "C", "A", "» a1"])
    }

    /// A list page shows tasks and events; the drop is counted among those.
    func testADropOnAListPageLandsAmongTheShownLines() throws {
        let (store, writer) = workspace()
        store.writePage(try page(NodeType.list, ["a note", "- [ ] a ^a", "another", "- [ ] b ^b", "- [ ] c ^c"]))
        try writer.moveRow(pageId: "p", from: 4, to: 1)
        XCTAssertEqual(lines(store), ["a note", "- [ ] a ^a", "another", "- [ ] c ^c", "- [ ] b ^b"])
        // On a task's own page every line is shown, so the same index means the line.
        store.writePage(try page(NodeType.task, ["a note", "- [ ] a ^a", "another", "- [ ] b ^b", "- [ ] c ^c"]))
        try writer.moveRow(pageId: "p", from: 4, to: 1)
        XCTAssertEqual(lines(store), ["a note", "- [ ] c ^c", "- [ ] a ^a", "another", "- [ ] b ^b"])
    }

    func testADropThatMovesNothingWritesNothing() throws {
        let (store, writer) = workspace()
        store.writePage(try page(NodeType.task, ["A", "» a1", "B"]))
        var changes = 0
        writer.onChange = { _ in changes += 1 }
        try writer.moveBlock(pageId: "p", from: 0, to: 1)   // into its own children
        try writer.moveBlock(pageId: "p", from: 2, to: 2)
        try writer.moveBlock(pageId: "p", from: 9, to: 0)
        XCTAssertEqual(changes, 0)
    }
}
