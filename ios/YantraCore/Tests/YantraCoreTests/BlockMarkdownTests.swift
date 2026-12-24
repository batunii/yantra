import XCTest
@testable import YantraCore

/// The marker typed at the start of a line, against Android's own `BlockMarkdown`
/// (`conformance/tools/oracle.sh`; `ui/node/BlockMarkdown.kt`).
final class BlockMarkdownTests: XCTestCase {

    struct MarkerCase: Decodable { let text, type: String; let become, rest: String? }

    func testEveryMarkerIsReadAsAndroidReadsIt() throws {
        let cases = try JSONDecoder().decode([MarkerCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent("pages/markers.json")))
        XCTAssertEqual(cases.count, 720)
        XCTAssertGreaterThan(cases.filter { $0.become != nil }.count, 100)
        var wrong: [String] = []
        for c in cases {
            let got = BlockMarkdown.match(c.text, currentType: c.type)
            if got?.type != c.become || got.map({ Array($0.rest.utf16) }) != c.rest.map({ Array($0.utf16) }) {
                wrong.append("\(c.text.debugDescription) in \(c.type): \(String(describing: got)) vs \(c.become ?? "nil") \(c.rest ?? "")")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(4))")
    }

    /// Only when text was added, so deleting back through a marker cannot fire it again
    /// (`BlockEditing.onValueChange`, ui/node/NodePageScreen.kt:2770).
    func testOnlyTypingFires() {
        XCTAssertEqual(BlockMarkdown.typed(old: "-", new: "- ", currentType: NodeType.paragraph), .init(type: NodeType.bullet, rest: ""))
        XCTAssertNil(BlockMarkdown.typed(old: "- a", new: "- ", currentType: NodeType.paragraph))
        XCTAssertNil(BlockMarkdown.typed(old: "- ", new: "- ", currentType: NodeType.paragraph))
        // Counted in UTF-16 units, as Kotlin's `length` is.
        XCTAssertNotNil(BlockMarkdown.typed(old: "- ", new: "- \u{301}", currentType: NodeType.paragraph))
    }

    /// The marker goes and the line changes kind in one write.
    func testBecomingWritesTheKindAndTheRest() throws {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("marker-\(UUID())")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = WorkspaceStore(root: dir, id: ""); store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "d")
        let page = try writer.createTopLevel(type: NodeType.list, title: "L")
        _ = try writer.addBlock(to: page, type: NodeType.paragraph, text: "-")
        let b = try XCTUnwrap(BlockMarkdown.typed(old: "-", new: "- milk", currentType: NodeType.paragraph))
        _ = try writer.convertBlock(pageId: page, index: 0, to: b.type, text: b.rest)
        XCTAssertEqual(store.readPage(page)?.blocks.map { PageCodec.encodeBlock($0) }, ["- milk"])
    }
}
