import XCTest
@testable import YantraCore

/// Lines chosen on a page or a list, and what can be done to them (the selection in NodePageScreen.kt).
final class LineChoiceTests: XCTestCase {

    private func page(_ blocks: [Block]) -> PageDoc {
        PageDoc(id: "p", type: NodeType.task, parent: nil, title: nil, modifiedAt: Date(timeIntervalSince1970: 0),
                device: "t", blocks: blocks)
    }
    private func task(_ id: String, _ status: TaskStatus = .open) -> Block { .task(TaskRef(id: id, title: id, status: status)) }

    func testChoosingIsAModeOfItsOwn() {
        var c = LineChoice()
        XCTAssertFalse(c.on)
        c.held("a")
        XCTAssertTrue(c.on)
        XCTAssertEqual(c.ids, ["a"])
        // The last one unticked leaves the page choosing, with nothing chosen.
        c.held("a")
        XCTAssertTrue(c.on)
        XCTAssertEqual(c.ids, [])
        c.flip("b"); c.flip("c"); c.flip("b")
        XCTAssertEqual(c.ids, ["c"])
        c.stop()
        XCTAssertFalse(c.on)
        XCTAssertEqual(c.ids, [])
    }

    func testSelectAllIsOfWhatCanBeSeenAndTakesItBack() {
        var c = LineChoice()
        c.start(all: [])
        XCTAssertTrue(c.on)
        XCTAssertFalse(c.hasAll([]), "an empty page is not all chosen")
        c.flip("a")
        c.all(["a", "b"])
        XCTAssertEqual(c.ids, ["a", "b"])
        XCTAssertTrue(c.hasAll(["a", "b"]))
        c.all(["a", "b"])
        XCTAssertEqual(c.ids, [])
        c.start(all: ["x", "y"])
        XCTAssertEqual(c.ids, ["x", "y"])
    }

    func testWhatIsChosenIsInThePagesOrder() {
        let p = page([task("z"), .prose("words"), task("a")])
        var c = LineChoice()
        c.flip("a"); c.flip("p~1"); c.flip("z"); c.flip("elsewhere")
        XCTAssertEqual(c.inOrder(on: p), ["z", "p~1", "a"])
        XCTAssertEqual(c.blocks(on: p), p.blocks)
    }

    /// A line without a name is known by its number, which a sync changes under the finger.
    func testTheChoiceStaysOnItsLinesWhenOthersCome() {
        let was = page([.prose("one"), .prose("two"), task("t"), .prose("three")])
        let now = page([.prose("new"), .prose("one"), .prose("two"), task("t")])
        var c = LineChoice()
        c.start(all: ["p~1", "t", "p~3"])
        c.follow(from: was, to: now)
        XCTAssertEqual(c.ids, ["p~2", "t"], "the line that has gone is no longer chosen")
        XCTAssertTrue(c.on)
        c.follow(from: now, to: nil)
        XCTAssertEqual(c.ids, [])
    }

    /// Of two lines that say the same, one chosen stays one chosen.
    func testTwinsAreNotBothLost() {
        let was = page([.prose("same"), .prose("same")])
        let now = page([.prose("new"), .prose("same"), .prose("same")])
        var c = LineChoice()
        c.start(all: ["p~0", "p~1"])
        c.follow(from: was, to: now)
        XCTAssertEqual(c.ids, ["p~1", "p~2"])
    }

    /// Changing another line's words, or this one's, on the same page does not untick it.
    func testWordsChangedElsewhereAreAnotherLine() {
        let was = page([.prose("one"), .prose("two")])
        let now = page([.prose("one"), .prose("two, changed")])
        var c = LineChoice()
        c.start(all: ["p~0", "p~1"])
        c.follow(from: was, to: now)
        XCTAssertEqual(c.ids, ["p~0"], "what the page no longer says was not what was chosen")
    }

    func testWhatCanBeDone() {
        typealias A = ChosenLines
        let words = Block.prose("x"), ink = Block.ink(id: "i"), image = Block.image(uri: "u")
        let listed = Block.bullet(ImageEmbed.of("pic"), indent: 0)
        let event = Block.event(EventRef(id: "e", title: "E", time: EventTime(start: LocalDateTime(date: LocalDate(year: 2027, month: 1, day: 1), hour: 9),
                                                                              end: LocalDateTime(date: LocalDate(year: 2027, month: 1, day: 1), hour: 10))))
        // A list shows tasks and events only, so nothing else is moved on to one.
        XCTAssertTrue(A([task("a"), event], onPage: true).canMove)
        XCTAssertFalse(A([task("a"), words], onPage: true).canMove)
        XCTAssertFalse(A([], onPage: true).canMove)

        XCTAssertEqual(A([words, image], onPage: true).copies, .words)
        XCTAssertEqual(A([image, listed, ink], onPage: true).copies, .pictures(["u", "pic"]))
        XCTAssertEqual(A([ink], onPage: true).copies, .nothing)
        XCTAssertEqual(A([], onPage: true).copies, .nothing)

        // Done is there on a list, and on a page with a task among them; it works while one is open.
        XCTAssertTrue(A([], onPage: false).showsDone)
        XCTAssertFalse(A([words], onPage: true).showsDone)
        XCTAssertTrue(A([words, task("a", .done)], onPage: true).showsDone)
        XCTAssertFalse(A([task("a", .done)], onPage: true).canFinish)
        XCTAssertTrue(A([task("a", .done), task("b", .inProgress)], onPage: true).canFinish)

        XCTAssertFalse(A([], onPage: true).canDelete)
        XCTAssertTrue(A([ink], onPage: true).canDelete)
    }

    func testTheQuestionBeforeDeleting() {
        XCTAssertEqual(ChosenLines([task("a")], onPage: true).question, "Delete 1 task?")
        XCTAssertEqual(ChosenLines([task("a"), task("b")], onPage: true).question, "Delete 2 tasks?")
        XCTAssertEqual(ChosenLines([.prose("x")], onPage: true).question, "Delete 1 block?")
        XCTAssertEqual(ChosenLines([.prose("x"), task("a")], onPage: true).question, "Delete 2 blocks?")
        XCTAssertEqual(ChosenLines([.prose("x"), task("a")], onPage: true).warning,
                       "Anything written inside a task goes with it. Lines indented under one stay.")
        XCTAssertEqual(ChosenLines([.prose("x")], onPage: true).warning, "Lines indented under these stay.")
    }

    func testWhatALineIsCalled() {
        XCTAssertEqual(ChosenLines.name(of: .ink(id: "i")), "Sketch")
        XCTAssertEqual(ChosenLines.name(of: .image(uri: "u")), "Picture")
        XCTAssertEqual(ChosenLines.name(of: .bullet(ImageEmbed.of("pic"), indent: 0)), "Picture")
        XCTAssertEqual(ChosenLines.name(of: .prose("  ")), "Empty line")
        XCTAssertEqual(ChosenLines.name(of: .prose("**Bold** words")), "Bold words")
    }
}
