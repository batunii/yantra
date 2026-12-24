import XCTest
@testable import YantraCore

/// A bullet or numbered line that is exactly one embed is a picture item (`ImageEmbed.kt`).
final class PictureItemTests: XCTestCase {

    struct EmbedCase: Decodable { let text: String; let id: String? }

    private var roots: [URL] = []
    override func tearDown() { roots.forEach { try? FileManager.default.removeItem(at: $0) }; roots = [] }

    private func workspace(_ id: String = "") throws -> (WorkspaceStore, WorkspaceWriter, String) {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("yantra-item-\(UUID().uuidString)")
        roots.append(root)
        let store = WorkspaceStore(root: root, id: id); store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "test")
        return (store, writer, try writer.createTopLevel(type: NodeType.list, title: "L"))
    }

    private func put(_ writer: WorkspaceWriter, _ page: String, _ lines: [String]) throws {
        try writer.editPage(page, change: .structural) { var p = $0; p.blocks = lines.map(PageCodec.parseBlock); return p }
    }

    private func has(_ store: WorkspaceStore, _ picture: String) -> Bool {
        FileManager.default.fileExists(atPath: store.imageFile(picture).path)
    }

    func testWhichTextsArePicturesIsAndroids() throws {
        let cases = try JSONDecoder().decode([EmbedCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent("pages/embeds.json")))
        XCTAssertEqual(cases.count, 10)
        for c in cases { XCTAssertEqual(ImageEmbed.idOf(c.text), c.id, c.text.debugDescription) }
        XCTAssertEqual(ImageEmbed.of("abc"), "![[image:abc]]")
    }

    /// The line is an ordinary list item: nothing about its bytes changes.
    func testAPictureItemIsWrittenAsItWasRead() {
        let page = "---\nid: p1\ntype: list\ntitle: L\nmodified_at: 2026-12-01T09:00:00Z\ndevice: a\n---\n- ![[image:abc]]\n1. ![[image:abc]]\n» - ![[image:abc]]\n"
        let doc = PageCodec.decode(page)
        XCTAssertEqual(doc.blocks.compactMap(\.picture), ["abc", "abc", "abc"])
        XCTAssertEqual(PageCodec.encode(doc), page)
    }

    func testDeletingAPictureItemTakesItsFile() throws {
        let (store, writer, list) = try workspace()
        for p in ["one", "two", "words", "line"] { store.writeImage(p, Data([1])) }
        try put(writer, list, ["- ![[image:one]]", "2. ![[image:two]]", "- see ![[image:words]]", "![[image:line]]"])
        try writer.removeBlock(pageId: list, index: 3)   // a picture line (`WorkspaceWriter.removeBlock`, Kotlin line 401)
        try writer.removeBlock(pageId: list, index: 2)   // words around it keep it words
        try writer.removeBlock(pageId: list, index: 1)
        try writer.removeBlock(pageId: list, index: 0)
        XCTAssertFalse(has(store, "one")); XCTAssertFalse(has(store, "two")); XCTAssertFalse(has(store, "line"))
        XCTAssertTrue(has(store, "words"))
    }

    /// Copy and paste makes a second line naming the same file; the file goes with the last one.
    func testAPictureAnotherLineStillNamesStays() throws {
        let (store, writer, list) = try workspace()
        let other = try writer.createTopLevel(type: NodeType.list, title: "M")
        store.writeImage("one", Data([1]))
        try put(writer, list, ["- ![[image:one]]"])
        try put(writer, other, ["![[image:one]]"])
        try writer.removeBlock(pageId: list, index: 0)
        XCTAssertTrue(has(store, "one"))
        try writer.removeBlock(pageId: other, index: 0)
        XCTAssertFalse(has(store, "one"))
    }

    func testDeletingATaskTakesThePicturesOnItsPage() throws {
        let (store, writer, list) = try workspace()
        let task = try writer.addBlock(to: list, type: NodeType.task, text: "T")
        store.writeImage("one", Data([1]))
        _ = try writer.addBlock(to: task, type: NodeType.bullet, text: "![[image:one]]")
        try writer.removeBlock(pageId: list, index: 0)
        XCTAssertFalse(FileManager.default.fileExists(atPath: store.pageFile(task).path))
        XCTAssertFalse(has(store, "one"))
    }

    func testMovingATaskAcrossWorkspacesTakesThePictureItems() throws {
        let (from, writer, list) = try workspace()
        let (to, there, otherList) = try workspace("shared")
        let task = try writer.addBlock(to: list, type: NodeType.task, text: "T")
        from.writeImage("one", Data([1])); from.writeImage("two", Data([2]))
        _ = try writer.addBlock(to: task, type: NodeType.bullet, text: "![[image:one]]")
        _ = try writer.addBlock(to: task, type: NodeType.numbered, text: "![[image:two]]")
        try WorkspaceMove.move(nodeId: task, toList: otherList, from: writer, to: there)
        XCTAssertEqual(try? Data(contentsOf: to.imageFile("one")), Data([1]))
        XCTAssertEqual(try? Data(contentsOf: to.imageFile("two")), Data([2]))
        XCTAssertFalse(has(from, "one")); XCTAssertFalse(has(from, "two"))
    }
}
