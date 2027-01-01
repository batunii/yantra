import XCTest
@testable import YantraCore

/// A picture is `![[image:<id>]]` with its bytes at `pages/<id>.jpg`, as Android writes it
/// (`NodeRepository.addImage`, data/repo/Repos.kt:207-221; `WorkspaceStore.imageFile`,
/// data/workspace/WorkspaceStore.kt:591). iOS used to put `.jpg` in the line too, which Android
/// reads as `<id>.jpg.jpg`. Those lines are on people's pages and their pictures must not be lost.
final class PictureLineTests: XCTestCase {

    private var dirs: [URL] = []
    override func tearDown() { dirs.forEach { try? FileManager.default.removeItem(at: $0) } }

    private func workspace(id: String = "") throws -> (WorkspaceStore, WorkspaceWriter, String) {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("pic-\(UUID())")
        dirs.append(dir)
        let store = WorkspaceStore(root: dir, id: id)
        store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "d")
        let list = try writer.createTopLevel(type: NodeType.list, title: "L")
        return (store, writer, list)
    }

    private func lines(_ store: WorkspaceStore, _ page: String) -> [String] {
        store.readPage(page)!.blocks.map { PageCodec.encodeBlock($0) }
    }

    private func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }

    /// A list holding one line as iOS used to write it, its file beside it.
    private func oldLine() throws -> (WorkspaceStore, WorkspaceWriter, String) {
        let (store, writer, list) = try workspace()
        store.writeImage("abc", Data([1, 2, 3]))
        try writer.editPage(list, change: .structural) { var p = $0; p.blocks = [.image(uri: "abc.jpg", raw: "![[image:abc.jpg]]")]; return p }
        // Written past `editPage`, which would tidy it: this is a file already on disk.
        var page = store.readPage(list)!
        page.blocks = [.image(uri: "abc.jpg")]
        store.writePage(page)
        XCTAssertEqual(lines(store, list), ["![[image:abc.jpg]]"])
        return (store, writer, list)
    }

    /// The app hands the writer the file's name; the line it writes holds the id.
    func testAPictureLineHoldsTheIdAlone() throws {
        let (store, writer, list) = try workspace()
        _ = try writer.addBlock(to: list, type: NodeType.image, text: "abc.jpg")
        _ = try writer.addBlock(to: list, type: NodeType.image, text: "def")
        XCTAssertEqual(lines(store, list), ["![[image:abc]]", "![[image:def]]"])
    }

    func testEitherLineFindsItsFile() throws {
        let (store, _, _) = try workspace()
        store.writeImage("abc", Data([1]))
        XCTAssertEqual(store.pictureFile("abc"), store.imageFile("abc"))
        XCTAssertEqual(store.pictureFile("abc.jpg"), store.imageFile("abc"))
        // Android's reading of the line comes first: a file that really is named so wins.
        store.writeImage("abc.jpg", Data([2]))
        XCTAssertEqual(store.pictureFile("abc.jpg"), store.imageFile("abc.jpg"))
    }

    /// Editing the page rewrites the old line, so Android finds the picture from then on.
    func testAnEditRewritesAnOldLine() throws {
        let (store, writer, list) = try oldLine()
        _ = try writer.addBlock(to: list, type: NodeType.bullet, text: "note")
        XCTAssertEqual(lines(store, list), ["![[image:abc]]", "- note"])
        XCTAssertTrue(exists(store.imageFile("abc")))
    }

    /// With no file to prove what the line meant, or nothing else to write, it is left alone.
    func testALineIsOnlyRewrittenWhenItsFileSaysSo() throws {
        let (store, writer, list) = try workspace()
        var page = store.readPage(list)!
        page.blocks = [.image(uri: "gone.jpg")]
        store.writePage(page)
        _ = try writer.addBlock(to: list, type: NodeType.bullet, text: "note")
        XCTAssertEqual(lines(store, list), ["![[image:gone.jpg]]", "- note"])

        let (other, otherWriter, otherList) = try oldLine()
        XCTAssertFalse(try otherWriter.editPage(otherList) { $0 })
        XCTAssertEqual(lines(other, otherList), ["![[image:abc.jpg]]"])
    }

    func testDeletingAPageTakesTheFileOfAnOldLine() throws {
        let (store, _, list) = try oldLine()
        store.deletePage(list)
        XCTAssertFalse(exists(store.imageFile("abc")))
    }

    func testMovingATaskCarriesThePictureOfEitherLine() throws {
        let (store, writer, list) = try workspace()
        let task = try writer.addBlock(to: list, type: NodeType.task, text: "t")
        _ = try writer.addBlock(to: task, type: NodeType.bullet, text: "x")
        store.writeImage("abc", Data([1, 2, 3]))
        store.writeImage("def", Data([4]))
        var page = store.readPage(task)!
        page.blocks = [.image(uri: "abc.jpg"), .image(uri: "def")]
        store.writePage(page)
        let (target, targetWriter, targetList) = try workspace(id: "w1")
        try WorkspaceMove.move(nodeId: task, toList: targetList, from: writer, to: targetWriter)
        XCTAssertEqual(try Data(contentsOf: target.imageFile("abc")), Data([1, 2, 3]))
        XCTAssertEqual(try Data(contentsOf: target.imageFile("def")), Data([4]))
    }

    // MARK: pasting one (`NodePageViewModel.pasteImage`)

    private func pasted(_ blocks: [Block], at index: Int) throws -> (lines: [String], caret: Int?) {
        let (store, writer, list) = try workspace()
        try writer.editPage(list, change: .structural) { var p = $0; p.blocks = blocks; return p }
        let caret = try writer.pastePicture("pic", on: list, at: index)
        return (lines(store, list), caret)
    }

    private func encoded(_ blocks: [Block]) -> [String] { blocks.map { PageCodec.encodeBlock($0) } }

    func testAPictureGoesUnderTheLineWithTheCaretAndANewLineFollows() throws {
        let r = try pasted([.prose("one"), .prose("two")], at: 0)
        XCTAssertEqual(r.lines, encoded([.prose("one"), .image(uri: "pic"), .prose(""), .prose("two")]))
        XCTAssertEqual(r.caret, 2)
    }

    func testOnAListLineItIsAnItemOfThatListAtItsDepth() throws {
        let r = try pasted([.numbered("one", indent: 1), .numbered("two", indent: 1)], at: 0)
        XCTAssertEqual(r.lines, encoded([.numbered("one", indent: 1), .numbered("![[image:pic]]", indent: 1), .numbered("", indent: 1),
                                 .numbered("two", indent: 1)]))
        XCTAssertEqual(r.caret, 2)
    }

    func testItTakesAnEmptyLinesPlaceButNotATasks() throws {
        let item = try pasted([.bullet("")], at: 0)
        XCTAssertEqual(item.lines, encoded([.bullet("![[image:pic]]"), .bullet("")]))
        XCTAssertEqual(item.caret, 1)
        let task = try pasted([.task(TaskRef(id: "t", title: ""))], at: 0)
        XCTAssertEqual(task.lines.count, 3, "an empty task is not replaced by a picture")
        XCTAssertEqual(task.caret, 2)
        XCTAssertNil(try pasted([.prose("one")], at: 4).caret)
    }
}
