import XCTest

/// Return, Backspace and the empty lines they leave on a page, as on Android (`PageLines`, `LineField`).
final class ReturnKeyUITests: YantraUITestCase {

    private func newLine(_ kind: String) {
        launch(route: "open:\(Fixture.plainTaskId)")
        let key = app.buttons.matching(NSPredicate(format: "label == %@", kind)).firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 8), "no \(kind) key on the page")
        key.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
    }

    private func reopen() {
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(row("Some notes on this task.").waitForExistence(timeout: 8), "the page did not open again")
    }

    /// A line that is not open. Its words are all its label says.
    private func row(_ words: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label == %@", words)).firstMatch
    }

    private func marked(_ words: String, _ marker: String) -> Bool {
        let frame = row(words).frame
        return app.staticTexts.matching(NSPredicate(format: "label == %@", marker)).allElementsBoundByIndex.contains {
            $0.frame.maxX <= frame.minX + 1 && abs($0.frame.minY - frame.minY) < 16
        }
    }

    private func attach(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name; shot.lifetime = .keepAlways
        add(shot)
    }

    /// In one go, at XCUITest's pace: every key after a Return has to find the new line. The keys are
    /// queued while the first line is being saved, as in run 52642720402.
    func testTwoLinesTypedInOneGoAreBothKept() {
        newLine("Note")
        app.typeText("milk\neggs and bread\n")
        attach("two-lines")
        XCTAssertTrue(row("milk").waitForExistence(timeout: 5), "the first line does not read milk")
        XCTAssertTrue(row("eggs and bread").waitForExistence(timeout: 5), "keys typed after the Return were lost")
        XCTAssertLessThan(row("milk").frame.minY, row("eggs and bread").frame.minY, "the second line is not under the first")
        // The last Return opened a third, with the keyboard still up.
        XCTAssertTrue(app.keyboards.firstMatch.exists, "Return put the keyboard away")
        XCTAssertTrue(el("page.line").exists, "the last Return opened no line")
        XCTAssertEqual(el("page.line").value as? String ?? "", "", "the line after the last Return is not empty")
        XCTAssertGreaterThan(el("page.line").frame.minY, row("eggs and bread").frame.minY, "the open line is not the one below")

        reopen()
        XCTAssertTrue(row("milk").exists, "the first line was not saved")
        XCTAssertTrue(row("eggs and bread").exists, "the second line was not saved")
    }

    /// A list counts on over each Return, and Return on its empty last item leaves it.
    func testAListGoesOnUntilReturnOnAnEmptyItem() {
        newLine("Numbered")
        app.typeText("milk\neggs\ntea\n\nafterwards\n")
        XCTAssertTrue(row("afterwards").waitForExistence(timeout: 5), "keys were lost on the way out of the list")
        attach("list-left")
        for (words, number) in [("milk", "1."), ("eggs", "2."), ("tea", "3.")] {
            XCTAssertTrue(row(words).exists, "no line reads \(words)")
            XCTAssertTrue(marked(words, number), "\(words) is not \(number)")
        }
        XCTAssertFalse(marked("afterwards", "4."), "Return on an empty item did not leave the list")
        XCTAssertFalse(app.staticTexts["4."].exists, "an empty item was left behind")
    }

    /// A tag on each of two tasks, typed in one go, lands on its own task.
    func testReturnOnATaskOpensAnother() {
        newLine("Task")
        app.typeText("Feed the cat #pets\nWater plants #home\n")
        XCTAssertTrue(row("Feed the cat").waitForExistence(timeout: 5), "the first task is not its words without the tag")
        XCTAssertTrue(row("Water plants").waitForExistence(timeout: 5), "the second task is not its words without the tag")
        reopen()
        let frame = row("Water plants").frame
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: app.frame.maxX - 30, dy: frame.midY)).tap()
        XCTAssertTrue(el("task.label.home").waitForExistence(timeout: 8), "#home is not on the second task")
        XCTAssertFalse(el("task.label.pets").exists, "the first task's tag is on the second")
    }

    /// Backspace on the empty line goes back to the one above, and the typing goes on at its end.
    func testBackspaceOnAnEmptyLineGoesBack() {
        newLine("Bullet")
        app.typeText("milk\n" + XCUIKeyboardKey.delete.rawValue + "shake\n")
        XCTAssertTrue(row("milkshake").waitForExistence(timeout: 5), "the writing did not go on at the end of the line above")
        XCTAssertTrue(marked("milkshake", "•"), "the line is no longer a bullet")
    }

    /// An empty line stays while the page is open, and is gone once it has been left.
    func testAnEmptyLineIsGoneOnceThePageIsLeft() {
        newLine("Note")
        app.typeText("milk\n")
        XCTAssertTrue(row("milk").waitForExistence(timeout: 5), "the line does not read milk")
        // Closed in the middle of it, the page still has the line, drawn as its prompt. So the check
        // at the end could fail.
        reopen()
        XCTAssertTrue(row("Write something…").exists, "Return made no line on the page")
        el("nav.back").tap()
        XCTAssertTrue(row("milk").waitForNonExistence(timeout: 5), "Back left the page open")
        reopen()
        XCTAssertTrue(row("milk").exists, "a line with words went with the empty one")
        XCTAssertFalse(row("Write something…").exists, "the empty line was left on the page")
    }

    /// Return no longer closes a line, so Done does.
    func testDoneClosesTheLineAndPutsTheKeyboardAway() {
        newLine("Note")
        app.typeText("milk")
        XCTAssertTrue(el("page.done").waitForExistence(timeout: 5), "nothing closes the line")
        el("page.done").tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5), "Done left the keyboard up")
        XCTAssertTrue(row("milk").exists, "the line was not saved")
        XCTAssertFalse(el("page.done").exists, "Done is offered with no line open")
    }
}
