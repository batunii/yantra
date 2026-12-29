import XCTest
@testable import YantraCore

/// Top-level lists and groups come out in one order every time the files are read.
///
/// Each has `Rank.first` and the index is a dictionary, whose order Swift seeds anew in every
/// process, so Home's lists changed places between launches (the first simulator run showed it).
final class HomeOrderTests: XCTestCase {

    func testTopLevelPagesWithTheSameRankComeOutInIdOrderEveryTime() throws {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("order-\(UUID())")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = WorkspaceStore(root: dir, id: ""); store.scaffold(name: "T", now: 0)
        let ids = ["list-d", "group-b", "list-a", "list-c", "group-e", "list-f"]
        for id in ids {
            let type = id.hasPrefix("group") ? NodeType.group : NodeType.list
            store.writePage(try XCTUnwrap(PageCodec.decode("---\nid: \(id)\ntype: \(type)\ntitle: \(id)\n---\n")))
        }
        let expected = ids.sorted()
        for _ in 0..<5 {
            let ix = WorkspaceIndex.read([store])
            XCTAssertEqual(ix.children(of: nil).map(\.id).filter(ids.contains), expected)
            XCTAssertEqual(ix.allLists.map(\.id).filter(ids.contains), expected.filter { $0.hasPrefix("list") })
        }
    }
}
