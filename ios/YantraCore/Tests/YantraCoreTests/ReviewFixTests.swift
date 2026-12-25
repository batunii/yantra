import XCTest
@testable import YantraCore

/// Faults a review of the branch found, each pinned as it was reproduced.
class ReviewFixCase: XCTestCase {
    private var roots: [URL] = []

    override func tearDown() {
        for r in roots { try? FileManager.default.removeItem(at: r) }
        roots = []
    }

    /// A workspace in a directory of its own, so that two of them have two lock files.
    func store(_ id: String = "") -> WorkspaceStore {
        let box = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        roots.append(box)
        let s = WorkspaceStore(root: box.appendingPathComponent("ws"), id: id)
        s.scaffold(name: "test", now: 1_787_000_000_000)
        return s
    }
    func writer(_ s: WorkspaceStore) -> WorkspaceWriter { WorkspaceWriter(store: s, device: "test") }
    func list(_ w: WorkspaceWriter, _ title: String = "List") throws -> String { try w.createTopLevel(type: NodeType.list, title: title) }
    func task(_ w: WorkspaceWriter, _ page: String, _ title: String, indent: Int = 0) throws -> String {
        try w.addBlock(to: page, type: NodeType.task, text: title, indent: indent)
    }
    func words(_ s: WorkspaceStore, _ page: String) -> [String] { (s.readPage(page)?.blocks ?? []).map { $0.text ?? "·" } }
    func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }
    func files(_ s: WorkspaceStore) -> [String] {
        ((try? FileManager.default.contentsOfDirectory(atPath: s.pagesDir.path)) ?? []).sorted()
    }

    /// Runs `body` on another thread and waits a moment for it. A write that has to wait for a lock
    /// is still waiting when this returns; the group says when it has finished.
    @discardableResult
    func elsewhere(_ body: @escaping () -> Void) -> DispatchGroup {
        let group = DispatchGroup()
        group.enter()
        Thread.detachNewThread { body(); group.leave() }
        _ = group.wait(timeout: .now() + 0.4)
        return group
    }
}

/// M7: an id read from a shared file is a file name, and must not be a path.
final class UnsafeIdTests: ReviewFixCase {
    func testAnIdWithAPathInItNeverReachesAFileOutsideTheWorkspace() throws {
        let mine = store(), other = store("other")
        let w = writer(mine)
        let l = try list(w)
        // Another workspace's drawing and page, as an id on a shared page could name them.
        let ink = other.pagesDir.appendingPathComponent("sketch.ink"), page = other.pagesDir.appendingPathComponent("page.md")
        try Data("strokes".utf8).write(to: ink)
        try Data("kept".utf8).write(to: page)
        let up = "../../../\(other.root.deletingLastPathComponent().lastPathComponent)/ws/pages"
        XCTAssertTrue(exists(mine.pagesDir.appendingPathComponent("\(up)/sketch.ink")), "the path the test means to reach")

        try w.editPage(l) { var p = $0; p.blocks = [.ink(id: "\(up)/sketch"), .task(TaskRef(id: "\(up)/page", title: "t"))]; return p }
        try w.removeBlock(pageId: l, index: 0)
        try w.removeBlock(pageId: l, index: 0)
        XCTAssertEqual(try Data(contentsOf: ink), Data("strokes".utf8))
        XCTAssertEqual(try Data(contentsOf: page), Data("kept".utf8))

        mine.writeInk("\(up)/sketch", [])
        mine.deletePage("\(up)/page")
        mine.deleteSmartList("../\(up)/page")
        mine.writeImage("\(up)/new", Data([1]))
        XCTAssertTrue(exists(ink)); XCTAssertTrue(exists(page))
        XCTAssertFalse(exists(other.pagesDir.appendingPathComponent("new.jpg")))
        XCTAssertNil(mine.readPage("\(up)/page"))
    }

    func testAPageWhoseFrontmatterNamesAPathIsWrittenBackWhereItWasRead() throws {
        let mine = store(), w = writer(mine)
        let l = try list(w)
        let text = String(decoding: try Data(contentsOf: mine.pageFile(l)), as: UTF8.self)
        try Data(text.replacingOccurrences(of: l, with: "../stolen").utf8).write(to: mine.pageFile(l))
        _ = try task(w, l, "a")
        XCTAssertEqual(words(mine, l), ["a"])
        XCTAssertFalse(exists(mine.root.appendingPathComponent("stolen.md")))
    }
}

/// H2 and M2: a move reads, copies and removes, and nothing may come in between or be left behind.
final class MoveSafetyTests: ReviewFixCase {
    func testASubtaskAddedWhileAMoveIsUnderWayIsNotDeletedWithIt() throws {
        let from = store(), to = store("shared")
        let source = writer(from), other = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        let parent = try task(source, l, "parent")

        var edit: DispatchGroup?
        try WorkspaceMove.moveLines([parent], to: target, from: source, to: destination, afterCopy: {
            edit = elsewhere {
                try? other.editPage(l) { var p = $0; p.blocks.append(.task(TaskRef(id: "late", title: "late", indent: 1))); return p }
            }
        })
        edit?.wait()
        XCTAssertEqual(words(to, target), ["parent"])
        XCTAssertEqual(words(from, l), ["late"])
    }

    func testALineInsertedAboveWhileAMoveIsUnderWayDoesNotChangeWhichLineGoes() throws {
        let from = store(), to = store("shared")
        let source = writer(from), other = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        try source.editPage(l) { var p = $0; p.blocks = [.bullet("goes")]; return p }

        var edit: DispatchGroup?
        try WorkspaceMove.moveLines(["\(l)~0"], to: target, from: source, to: destination, afterCopy: {
            edit = elsewhere {
                try? other.editPage(l) { var p = $0; p.blocks.insert(.bullet("new"), at: 0); return p }
            }
        })
        edit?.wait()
        XCTAssertEqual(words(to, target), ["goes"])
        XCTAssertEqual(words(from, l), ["new"])
    }

    func testMovingToAListThatHasGoneCopiesNothing() throws {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source)
        let t = try task(source, l, "has notes")
        _ = try source.addBlock(to: t, type: NodeType.paragraph, text: "a note")
        let before = files(to)
        XCTAssertThrowsError(try WorkspaceMove.moveLines([t], to: "no-such-list", from: source, to: destination))
        XCTAssertEqual(files(to), before)
        XCTAssertEqual(words(from, l), ["has notes"])
    }

    func testMovingOutOfAReadOnlyWorkspaceCopiesNothing() throws {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source), target = try list(destination, "Theirs")
        let t = try task(source, l, "has notes")
        _ = try source.addBlock(to: t, type: NodeType.paragraph, text: "a note")
        from.writeManifest(Manifest(formatVersion: 99, name: "newer", createdAt: 1))
        let before = files(to)
        XCTAssertThrowsError(try WorkspaceMove.moveLines([t], to: target, from: source, to: destination))
        XCTAssertThrowsError(try WorkspaceMove.move(nodeId: t, toList: target, from: source, to: destination))
        XCTAssertEqual(files(to), before)
        XCTAssertEqual(words(to, target), [])
    }

    /// The destination is a line with no page yet, so the move makes one.
    func testMovingOntoATaskThatHasNoPageYet() throws {
        let from = store(), to = store("shared")
        let source = writer(from), destination = writer(to)
        let l = try list(source), there = try list(destination, "Theirs")
        let t = try task(source, l, "goes"), holder = try task(destination, there, "holder")
        XCTAssertEqual(try WorkspaceMove.moveLines([t], to: holder, from: source, to: destination), 1)
        XCTAssertEqual(words(to, holder), ["goes"])
        XCTAssertEqual(words(from, l), [])
    }

    /// Within one workspace the line's number was read before the lock was taken.
    func testMovingOneTaskTakesItsOwnLineEvenWhenThePageMovedMeanwhile() throws {
        let s = store(), w = writer(s)
        let l = try list(w), target = try list(w, "Target")
        _ = try task(w, l, "stays")
        let t = try task(w, l, "goes")
        let lock = WorkspaceLock(root: s.root)
        lock.lock()
        let move = elsewhere { try? w.moveTask(t, toList: target) }
        var page = try XCTUnwrap(s.readPage(l))
        page.blocks.insert(.bullet("synced in"), at: 0)
        s.writePage(page)
        lock.unlock()
        move.wait()
        XCTAssertEqual(words(s, target), ["goes"])
        XCTAssertEqual(words(s, l), ["synced in", "stays"])
    }
}
