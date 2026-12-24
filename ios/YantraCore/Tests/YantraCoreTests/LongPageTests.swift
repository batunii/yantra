import XCTest
@testable import YantraCore

/// A page's lines are ranked by position, as `PageMapper` ranks them
/// (data/workspace/PageMapper.kt:99, `Rank.at(i)`). That rule is read from the Kotlin, which needs
/// Room and cannot be run here; the ranks themselves are checked against Kotlin's in
/// `ConformanceTests.testRanksAreKotlins`.
final class LongPageTests: XCTestCase {

    private var dirs: [URL] = []
    override func tearDown() { dirs.forEach { try? FileManager.default.removeItem(at: $0) } }

    func testAPageOfTwoThousandLinesIsReadInOrder() throws {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("long-\(UUID())")
        dirs.append(dir)
        let store = WorkspaceStore(root: dir, id: "")
        store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "d")
        let list = try writer.createTopLevel(type: NodeType.list, title: "L")
        var page = try XCTUnwrap(store.readPage(list))
        page.blocks = (0..<2000).map { .bullet("line \($0)") }
        store.writePage(page)

        let kids = WorkspaceIndex.read(store).children(of: list)
        XCTAssertEqual(kids.map { $0.title ?? "" }, (0..<2000).map { "line \($0)" })
        XCTAssertEqual(kids.map(\.rank), (0..<2000).map { Rank.at($0) })
    }
}
