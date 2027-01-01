import XCTest

/// A line held and carried to another place, on a page and on a list (`PageRow` in NodePageScreen.kt).
///
/// The simulator's press is one still finger for an exact time. How the hold feels beside a scroll,
/// and the ticks under it, can only be felt on a phone.
final class CarryingUITests: YantraUITestCase {

    /// By its name on a list: the player at the foot of one says the name of what is running too.
    private func words(_ said: String) -> XCUIElement {
        let row = el("task.row.\(said)")
        if row.exists { return row }
        return app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    /// Where the words are, once they are there.
    private func top(_ said: String, file: StaticString = #filePath, line: UInt = #line) -> CGFloat {
        let e = words(said)
        XCTAssertTrue(e.waitForExistence(timeout: 8), "nothing says \(said)", file: file, line: line)
        return e.frame.minY
    }

    private func carry(_ said: String, to other: String, past: CGFloat) {
        let from = words(said).coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        let to = words(other).coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).withOffset(CGVector(dx: 0, dy: past))
        from.press(forDuration: 0.9, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.4)
    }

    private func waitUntil(_ said: String, isAbove other: String, _ message: String) {
        let above = NSPredicate { _, _ in self.words(said).frame.minY < self.words(other).frame.minY }
        let done = expectation(for: above, evaluatedWith: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [done], timeout: 5), .completed, message)
    }

    private let note = "Some notes on this task."

    func testALineOfAPageIsCarriedUp() {
        launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertLessThan(top(note), top(Fixture.subtask), "the page does not begin as the fixture wrote it")

        carry(Fixture.subtask, to: note, past: -30)
        waitUntil(Fixture.subtask, isAbove: note, "the task was carried up and did not stay there")
        XCTAssertFalse(app.keyboards.firstMatch.exists, "letting go of a line opened it")

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertLessThan(top(Fixture.subtask), top(note), "the new order was not written")
    }

    func testALineHeldAndLetGoStays() {
        launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertLessThan(top(note), top(Fixture.subtask))
        // Writing is not carried: a drag that begins on it is a scroll, however long it was held.
        carry(note, to: Fixture.subtask, past: 30)
        XCTAssertLessThan(top(note), top(Fixture.subtask), "a line of writing was carried")
    }

    func testARowOfAListIsCarriedDown() {
        launch(route: "settings")
        tap("settings.order.AS_WRITTEN")
        launch(route: "open:\(Fixture.listId)", reset: false)
        XCTAssertLessThan(top(Fixture.plainTask), top(Fixture.overdueTask), "the list is not as written")

        carry(Fixture.plainTask, to: Fixture.overdueTask, past: 24)
        waitUntil(Fixture.overdueTask, isAbove: Fixture.plainTask, "the task was carried down and did not stay there")

        launch(route: "open:\(Fixture.listId)", reset: false)
        XCTAssertLessThan(top(Fixture.overdueTask), top(Fixture.plainTask), "the new order was not written")
    }

    /// Put in order by a rule, a list says so and leaves the row where it is.
    func testASortedListSaysWhyARowStays() {
        launch(route: "open:\(Fixture.listId)")
        XCTAssertLessThan(top(Fixture.startedTask), top(Fixture.plainTask))
        carry(Fixture.startedTask, to: Fixture.plainTask, past: 24)
        let why = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Sorted by ")).firstMatch
        XCTAssertTrue(why.waitForExistence(timeout: 5), "nothing said why the task did not move")
        XCTAssertTrue(why.label.hasSuffix("choose \u{201C}As written\u{201D} in Settings to arrange by hand"), why.label)
        XCTAssertLessThan(top(Fixture.startedTask), top(Fixture.plainTask), "a sorted list was put in another order")
    }
}
