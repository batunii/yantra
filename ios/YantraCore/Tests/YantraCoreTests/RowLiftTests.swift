import XCTest
@testable import YantraCore

final class RowLiftTests: XCTestCase {

    /// Rows of these heights under each other, from 8 down, with 3 between them.
    private func rows(_ heights: [Double], gap: Double = 3) -> [RowLift<Int>.Row] {
        var top = 8.0
        return heights.enumerated().map { i, h in
            defer { top += h + gap }
            return .init(key: i, top: top, height: h)
        }
    }

    func testARowChangesPlacesWhenItsEdgePassesTheMiddleOfTheNext() throws {
        // Tops 8, 51, 94, 137.
        var l = try XCTUnwrap(RowLift(0, of: rows([40, 40, 40, 40]), at: 20))
        XCTAssertFalse(l.move(to: 42), "its foot is at 70, short of the middle of the next, 71")
        XCTAssertNil(l.target)
        XCTAssertTrue(l.move(to: 44))
        XCTAssertEqual(l.order, [1, 0, 2, 3])
        XCTAssertEqual(l.target, 1)
        XCTAssertEqual(l.offset(of: 0), 24, "under the finger")
        XCTAssertEqual(l.offset(of: 1), -43, "up into its slot")
        XCTAssertEqual(l.offset(of: 2), 0)
        XCTAssertFalse(l.move(to: 44), "and stays there")
        XCTAssertTrue(l.move(to: 25))
        XCTAssertEqual(l.order, [0, 1, 2, 3])
        XCTAssertNil(l.target, "back where it was is nowhere new")
        XCTAssertTrue(l.moved)
    }

    /// Held near its foot, a tall one goes by its edge and not by the finger; and it never swaps back.
    func testATallRowSettles() throws {
        var l = try XCTUnwrap(RowLift(2, of: rows([30, 30, 300, 30]), at: 360))
        XCTAssertTrue(l.move(to: 340), "its top is at 54, above the middle of the one before, 56")
        XCTAssertEqual(l.order, [0, 2, 1, 3])
        for _ in 0..<5 { XCTAssertFalse(l.move(to: 340)) }
        XCTAssertTrue(l.move(to: 300))
        XCTAssertEqual(l.target, 0)
    }

    func testAQuickFingerPassesSeveralAndStopsAtTheEnds() throws {
        var l = try XCTUnwrap(RowLift(0, of: rows([40, 40, 20, 40]), at: 20))
        XCTAssertTrue(l.move(to: 900))
        XCTAssertEqual(l.order, [1, 2, 3, 0])
        XCTAssertEqual(l.offset(of: 3), -43)
        XCTAssertTrue(l.move(to: -900))
        XCTAssertEqual(l.order, [0, 1, 2, 3])
    }

    /// Let go without going anywhere is a hold, and the smallest stray does not make it a drop.
    func testTravelIsTheFurthestItHasBeen() throws {
        var l = try XCTUnwrap(RowLift(1, of: rows([40, 40]), at: 60))
        _ = l.move(to: 66)
        XCTAssertLessThan(l.travel, RowLift<Int>.slop)
        _ = l.move(to: 72); _ = l.move(to: 60)
        XCTAssertEqual(l.travel, 12)
        XCTAssertFalse(l.moved)
    }

    func testThePageGoesAlongNearItsEdgesOnceTheFingerHasTravelled() throws {
        var l = try XCTUnwrap(RowLift(1, of: rows([40, 40, 40]), at: 60))
        XCTAssertEqual(l.push(at: 10, of: 600), 0, "picked up inside the band")
        _ = l.move(to: 81)
        XCTAssertEqual(l.push(at: 36, of: 600), -0.5)
        XCTAssertEqual(l.push(at: -40, of: 600), -1)
        XCTAssertEqual(l.push(at: 300, of: 600), 0)
        XCTAssertEqual(l.push(at: 564, of: 600), 0.5)
        XCTAssertEqual(l.push(at: 700, of: 600), 1)
        XCTAssertEqual(l.push(at: 5, of: 0), 0)
    }

    /// The page moved under the finger as the row was picked up: it comes to the finger.
    func testARowIsHeldWhereTheFingerIs() throws {
        let l = try XCTUnwrap(RowLift(1, of: rows([40, 40]), at: 200))
        XCTAssertEqual(l.offset(of: 1), 109, "by its foot")
        XCTAssertEqual(l.offset(of: 0), 0)
    }

    func testARowThatIsNotThereIsNotLifted() {
        XCTAssertNil(RowLift(7, of: rows([40]), at: 10))
        XCTAssertNil(RowLift(1, of: [.init(key: 1, top: 0, height: 4), .init(key: 1, top: 4, height: 4)], at: 1))
    }
}

/// The drop: one write, of the page the finger saw, or none.
final class RowDropTests: XCTestCase {
    private var root: URL!
    private var store: WorkspaceStore!
    private var writer: WorkspaceWriter!
    private var page = ""

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appendingPathComponent("lift-\(UUID().uuidString)")
        store = WorkspaceStore(root: root)
        store.scaffold(name: "T", now: 0)
        writer = WorkspaceWriter(store: store, device: "d")
        page = try writer.createTopLevel(type: NodeType.list, title: "L")
    }
    override func tearDown() { try? FileManager.default.removeItem(at: root) }

    private func fill(_ blocks: [Block]) throws { _ = try writer.editPage(page) { var p = $0; p.blocks = blocks; return p } }
    private var blocks: [Block] { store.readPage(page)?.blocks ?? [] }
    private func says() -> [String] { blocks.map { String(repeating: ">", count: $0.indent) + ($0.text ?? "") } }
    private func task(_ id: String, _ indent: Int = 0) -> Block { Block.task(TaskRef(id: id, title: id)).withIndent(indent) }

    func testADropTakesWhatIsIndentedUnderTheLine() throws {
        try fill([task("a"), task("a1", 1), task("a2", 1), task("b"), task("c")])
        XCTAssertEqual(try writer.moveRow(pageId: page, from: 0, to: 3, of: blocks), .moved)
        XCTAssertEqual(says(), ["b", "a", ">a1", ">a2", "c"])
        XCTAssertEqual(try writer.moveRow(pageId: page, from: 1, to: 2, of: blocks), .unchanged, "inside its own children")
        XCTAssertEqual(says(), ["b", "a", ">a1", ">a2", "c"])
    }

    /// The page is not the one the finger saw: a sync came in between. Nothing is moved by a number
    /// that means another line now.
    func testADropOnAPageThatChangedWritesNothing() throws {
        try fill([task("a"), task("b"), .prose("x")])
        let seen = blocks
        try fill([.prose("new"), task("a"), task("b"), .prose("x")])
        XCTAssertEqual(try writer.moveRow(pageId: page, from: 0, to: 2, of: seen), .changed)
        XCTAssertEqual(says(), ["new", "a", "b", "x"])
        XCTAssertEqual(try writer.moveRow(pageId: "nowhere", from: 0, to: 2, of: seen), .changed)
    }

    /// A list draws its open tasks, and the finished ones apart. Put among the rows that are drawn, a
    /// row lands in the file where it was seen to, and every line not drawn stays.
    func testADropAmongTheRowsDrawn() throws {
        try fill([task("a"), .prose("words"), task("done"), task("b"), task("c"), .prose("end")])
        XCTAssertEqual(try writer.moveRow(pageId: page, from: 0, to: 1, among: [0, 3, 4], of: blocks), .moved)
        XCTAssertEqual(says(), ["words", "done", "b", "a", "c", "end"])
        XCTAssertEqual(try writer.moveRow(pageId: page, from: 2, to: 2, among: [2, 3, 4], of: blocks), .moved)
        XCTAssertEqual(says(), ["words", "done", "a", "c", "b", "end"])
        XCTAssertEqual(try writer.moveRow(pageId: page, from: 4, to: 0, among: [2, 3, 4], of: blocks), .moved)
        XCTAssertEqual(says(), ["words", "done", "b", "a", "c", "end"])
    }
}
