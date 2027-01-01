import XCTest
@testable import YantraCore

/// What a `[[` on a page's line offers (`searchLinkTargets`, Daos.kt), and where a page points
/// (`linkedNodes`, NodePageViewModel.kt).
final class PageLinksTests: XCTestCase {

    private func index(_ nodes: [(id: String, type: String, title: String?, done: Bool)]) -> WorkspaceIndex {
        var ix = WorkspaceIndex()
        for n in nodes {
            ix.nodes[n.id] = Node(id: n.id, workspaceId: "", parentId: nil, type: n.type, title: n.title, rank: "", done: n.done,
                                  inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
        }
        return ix
    }

    func testTasksByHowTheyMatch() {
        let ix = index([
            ("1", NodeType.task, "Call the bank about milk", false),
            ("2", NodeType.task, "Milk and eggs", false),
            ("3", NodeType.task, "milk", true),
            ("4", NodeType.task, "Milkshake", false),
            ("5", NodeType.list, "Milk", false),
            ("6", NodeType.paragraph, "milk", false),
            ("7", NodeType.task, "Tea", false),
            ("8", NodeType.task, "", false),
            ("9", NodeType.task, nil, false),
        ])
        // Beginning with it, then open before done, then the shorter.
        XCTAssertEqual(ix.linkTargets(" MILK ", except: []).map(\.id), ["4", "2", "3", "1"])
        XCTAssertEqual(ix.linkTargets("milk", except: ["4", "1"]).map(\.id), ["2", "3"])
        XCTAssertEqual(ix.linkTargets("nothing", except: []).map(\.id), [])
        // With nothing typed yet there is still something to offer.
        XCTAssertEqual(ix.linkTargets("", except: []).map(\.id), ["7", "4", "2", "1", "3"])
    }

    func testNoMoreThanTwelveAndAlwaysInOneOrder() {
        let ix = index((0..<40).map { ("n\(String(format: "%02d", $0))", NodeType.task, "same", false) })
        let first = ix.linkTargets("same", except: []).map(\.id)
        XCTAssertEqual(first, (0..<12).map { "n\(String(format: "%02d", $0))" })
    }

    func testWhereAPagePointsInTheOrderItIsSaid() {
        let ix = index([("a", NodeType.task, "A", false), ("b", NodeType.task, "B", false), ("c", NodeType.list, "C", false)])
        let blocks: [Block] = [
            .prose("see [[B|^b]] and [[gone|^zz]]"), .ink(id: "i"),
            .task(TaskRef(id: "t", title: "ask [[A|^a]], [[B|^b]]")), .bullet("[[C|^c]]"),
        ]
        XCTAssertEqual(ix.linked(from: "about [[A|^a]]", blocks).map(\.id), ["a", "b", "c"])
        XCTAssertEqual(ix.linked(from: nil, blocks).map(\.id), ["b", "a", "c"])
        XCTAssertEqual(ix.linked(from: nil, [.prose("nothing")]).map(\.id), [])
    }
}
