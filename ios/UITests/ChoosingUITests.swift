import XCTest

/// Lines chosen on a page and on a list: the selection in NodePageScreen.kt.
final class ChoosingUITests: YantraUITestCase {

    private let note = "Some notes on this task."

    private func words(_ said: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    private func line(_ said: String) -> XCUIElement { el("choose.line.\(said)") }

    private func waitForCount(_ n: Int, _ message: String = "", file: StaticString = #filePath, line: UInt = #line) {
        let said = app.staticTexts.matching(NSPredicate(format: "label == %@", "\(n) selected")).firstMatch
        XCTAssertTrue(said.waitForExistence(timeout: 5), "the page does not say \(n) selected. \(message)", file: file, line: line)
    }

    private func hold(_ element: XCUIElement) {
        XCTAssertTrue(element.waitForExistence(timeout: 8), "there is nothing to hold")
        element.press(forDuration: 1)
    }

    private func press(_ key: String) {
        let k = el("choose.\(key)")
        XCTAssertTrue(k.waitForExistence(timeout: 5), "no \(key) key")
        XCTAssertTrue(k.isEnabled, "\(key) is dimmed")
        k.tap()
    }

    private func answer(_ question: String, _ button: String) {
        let alert = app.alerts[question]
        XCTAssertTrue(alert.waitForExistence(timeout: 5), "nobody asked \(question)")
        alert.buttons[button].tap()
    }

    func testLinesOfAPageAreChosenAndDeleted() {
        launch(route: "open:\(Fixture.plainTaskId)")
        hold(words(Fixture.subtask))
        waitForCount(1, "a task held and let go is the way in")
        XCTAssertTrue(line(Fixture.subtask).isSelected)
        XCTAssertFalse(line(note).isSelected)
        XCTAssertFalse(app.keyboards.firstMatch.exists)

        // A tap ticks the line. It does not open it to be written on.
        line(note).tap()
        waitForCount(2)
        XCTAssertFalse(el("page.line").exists, "a tap opened the line it ticked")
        // A note cannot be filed on a list, so the key is dimmed.
        XCTAssertFalse(el("choose.Move to\u{2026}").isEnabled)

        el("choose.all").tap()
        waitForCount(6)
        el("choose.all").tap()
        waitForCount(0, "unticking the last line leaves the page choosing")
        XCTAssertFalse(el("choose.Delete").isEnabled)

        line(note).tap(); line(Fixture.subtask).tap()
        press("Delete")
        answer("Delete 2 blocks?", "Keep")
        waitForCount(2)
        press("Delete")
        answer("Delete 2 blocks?", "Delete")
        XCTAssertTrue(el("choose.count").waitForNonExistence(timeout: 5), "the page is still choosing")
        XCTAssertTrue(words(note).waitForNonExistence(timeout: 5), "the note is still on the page")

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(el("picture.open.fixture-image").waitForExistence(timeout: 8), "a line that was not chosen went too")
        XCTAssertFalse(words(note).exists, "the note came back")
        XCTAssertFalse(words(Fixture.subtask).exists, "the task came back")
    }

    /// With words selected in the open line, the page is one key away.
    func testWholePageFromWordsSelected() {
        launch(route: "open:\(Fixture.plainTaskId)")
        words(note).tap()
        XCTAssertTrue(el("page.line").waitForExistence(timeout: 5), "the line did not open")
        let whole = app.buttons["Whole page"]
        XCTAssertFalse(whole.exists, "offered with nothing selected")
        el("page.line").coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.5)).doubleTap()
        XCTAssertTrue(whole.waitForExistence(timeout: 5), "a word is selected and the page is not offered")
        whole.tap()
        waitForCount(6)
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5), "the keyboard stayed")
        el("choose.stop").tap()
        XCTAssertTrue(app.buttons["Task"].waitForExistence(timeout: 5), "the keys for a line did not come back")
    }

    func testRowsOfAListAreFinishedTogether() {
        launch(route: "open:\(Fixture.listId)")
        hold(el("task.row.\(Fixture.plainTask)"))
        waitForCount(1)
        line(Fixture.warnedTask).tap()
        waitForCount(2)
        press("Done")
        XCTAssertTrue(el("choose.count").waitForNonExistence(timeout: 5), "the list is still choosing")
        for name in [Fixture.plainTask, Fixture.warnedTask] {
            let done = expectation(for: NSPredicate(format: "label == %@", "Mark not done"), evaluatedWith: el("task.check.\(name)"))
            XCTAssertEqual(XCTWaiter.wait(for: [done], timeout: 5), .completed, "\(name) was chosen and is not done")
        }
        XCTAssertEqual(el("task.check.\(Fixture.overdueTask)").label, "Mark done", "a task that was not chosen is done")
    }

    func testRowsOfAListAreMovedTogether() {
        launch(route: "open:\(Fixture.listId)")
        hold(el("task.row.\(Fixture.plainTask)"))
        line(Fixture.overdueTask).tap()
        waitForCount(2)
        press("Move to\u{2026}")
        XCTAssertTrue(app.staticTexts["2 tasks"].waitForExistence(timeout: 5), "the sheet does not say what is going")
        let kitchen = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", Fixture.groupedList)).firstMatch
        XCTAssertTrue(kitchen.waitForExistence(timeout: 5), "\(Fixture.groupedList) is not offered")
        kitchen.tap()
        XCTAssertTrue(el("task.row.\(Fixture.plainTask)").waitForNonExistence(timeout: 5), "the task is still on its list")

        launch(route: "open:fixture-grouped", reset: false)
        XCTAssertTrue(el("task.row.\(Fixture.plainTask)").waitForExistence(timeout: 8), "the task is not on the other list")
        XCTAssertTrue(el("task.row.\(Fixture.overdueTask)").exists, "only one of the two arrived")
    }

    /// Back leaves choosing before it leaves the page.
    func testASwipeBackStopsChoosingFirst() {
        launch(route: "open:\(Fixture.listId)")
        hold(el("task.row.\(Fixture.plainTask)"))
        waitForCount(1)
        let edge = app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: 1, dy: 0))
        edge.press(forDuration: 0.05, thenDragTo: edge.withOffset(CGVector(dx: 250, dy: 0)))
        XCTAssertTrue(el("choose.count").waitForNonExistence(timeout: 5), "the swipe did not stop the choosing")
        XCTAssertTrue(el("task.row.\(Fixture.plainTask)").waitForExistence(timeout: 5), "the swipe left the list as well")
    }
}
