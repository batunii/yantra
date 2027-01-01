import XCTest

/// What becomes of the line being written when it is left: read once, and never lost when it cannot be
/// saved (`LeavingALine`, `TaskPageView.commit`).
final class LeavingALineUITests: YantraUITestCase {

    private let note = "Some notes on this task."

    private func row(_ words: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label == %@", words)).firstMatch
    }
    private func open(_ extra: [String] = [], reset: Bool = true) {
        launch(route: "open:\(Fixture.plainTaskId)", extra: extra, reset: reset)
        XCTAssertTrue(el("page.focus").waitForExistence(timeout: 8), "the page did not open")
    }
    private func newLine(_ kind: String) {
        tapKey(kind)
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
    }
    private func says(_ words: String) -> Bool {
        let told = NSPredicate(format: "label CONTAINS %@", words)
        return app.staticTexts.matching(told).firstMatch.waitForExistence(timeout: 3)
    }
    private var typed: String? { el("page.line").value as? String }

    // MARK: read once

    /// Left by Back, with no Return.
    func testANewTaskLeftByBackIsRead() {
        open()
        newLine("Task")
        app.typeText("Call mom tomorrow 6pm")
        XCTAssertEqual(typed, "Call mom tomorrow 6pm", "the field was rewritten while it was typed in")
        el("nav.back").tap()
        XCTAssertTrue(el("page.line").waitForNonExistence(timeout: 5), "Back left the page open")
        open(reset: false)
        XCTAssertTrue(row("Call mom").waitForExistence(timeout: 5), "the title is not its words without the time")
        openPage(ofLine: "Call mom")
        XCTAssertTrue(el("task.due").waitForExistence(timeout: 8), "the day and the time are not on the task")
        XCTAssertTrue(el("task.due").label.contains("Tomorrow"), "it is due on another day")
    }

    /// A title that was there already is somebody's words.
    func testAnOldTitleIsNotRead() {
        open()
        newLine("Task")
        app.typeText("Meeting")
        el("page.done").tap()
        XCTAssertTrue(row("Meeting").waitForExistence(timeout: 5), "the task was not saved")
        row("Meeting").tap()
        XCTAssertTrue(el("page.line").waitForExistence(timeout: 5), "the line did not open")
        app.typeText(" at 6pm")
        el("page.done").tap()
        XCTAssertTrue(row("Meeting at 6pm").waitForExistence(timeout: 5), "an edited title lost its time")
        openPage(ofLine: "Meeting at 6pm")
        XCTAssertTrue(el("page.focus").waitForExistence(timeout: 8), "the task's page did not open")
        XCTAssertFalse(el("task.due").exists, "an edited title was read")
    }

    /// "[] " on an empty line makes a task as the Task key does, and it is read as one.
    func testATaskMadeByItsMarkerIsRead() {
        open()
        newLine("Note")
        app.typeText("[] Call mom tomorrow 6pm")
        el("page.done").tap()
        XCTAssertTrue(row("Call mom").waitForExistence(timeout: 5), "the title is not its words without the time")
        openPage(ofLine: "Call mom")
        XCTAssertTrue(el("task.due").waitForExistence(timeout: 8), "the day and the time are not on the task")
        XCTAssertTrue(el("task.due").label.contains("Tomorrow"), "it is due on another day")
    }

    /// Return in the middle of a title that was there already: the words it moves down are not new.
    func testAnOldTitleInTwoIsNotRead() {
        open()
        newLine("Task")
        app.typeText("Strawberries")
        el("page.done").tap()
        XCTAssertTrue(row("Strawberries").waitForExistence(timeout: 5), "the task was not saved")
        row("Strawberries").tap()
        XCTAssertTrue(el("page.line").waitForExistence(timeout: 5), "the line did not open")
        app.typeText(" tomorrow 6pm")
        XCTAssertEqual(typed, "Strawberries tomorrow 6pm", "the line does not hold what was typed")
        // The nearest edge of a word to the gap, as in `SplitLineUITests`.
        let font = UIFont.systemFont(ofSize: 14.5)
        let gap: CGFloat = ("Strawberries" as NSString).size(withAttributes: [.font: font]).width
        let start = el("page.line").coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
        start.withOffset(CGVector(dx: gap, dy: 0)).tap()
        // Two taps close together are a double tap, and Return would replace a word.
        Thread.sleep(forTimeInterval: 1)
        app.typeText("\n")
        let below = NSPredicate(format: "value CONTAINS %@ AND NOT (value CONTAINS %@)", "tomorrow 6pm", "Strawberries")
        XCTAssertTrue(app.textViews.matching(below).firstMatch.waitForExistence(timeout: 5), "the line was not split")
        el("page.done").tap()
        let kept = NSPredicate(format: "label CONTAINS %@", "tomorrow 6pm")
        XCTAssertTrue(app.buttons.matching(kept).firstMatch.waitForExistence(timeout: 5), "words of an old title were read")
    }

    // MARK: a save that is refused

    func testALineThatCannotBeSavedStaysOpenAndComesBack() {
        open(["-uitest-readonly"])
        XCTAssertTrue(row(note).waitForExistence(timeout: 5), "the fixture's note is not there")
        row(note).tap()
        XCTAssertTrue(el("page.line").waitForExistence(timeout: 5), "the line did not open")
        app.typeText(" And more.")
        let words = typed ?? ""
        XCTAssertTrue(words.contains("And more."), "the typing did not arrive")
        el("page.done").tap()
        XCTAssertTrue(says("Read-only"), "nobody was told")
        XCTAssertEqual(typed, words, "the words went with a save that was refused")

        // Return saves as well, and its break does not stay in the line.
        app.typeText("\n")
        XCTAssertEqual(typed, words, "a refused Return changed the line")

        el("nav.back").tap()
        XCTAssertTrue(says("keeps what you typed"), "leaving said nothing of the words")

        // Still refused: in their field again. Once it can be written: on the page.
        open(["-uitest-readonly"], reset: false)
        XCTAssertTrue(el("page.line").waitForExistence(timeout: 5), "the words did not come back")
        XCTAssertEqual(typed, words)
        el("nav.back").tap()
        XCTAssertTrue(el("page.line").waitForNonExistence(timeout: 5), "Back left the page open")
        open(reset: false)
        XCTAssertTrue(row(words).waitForExistence(timeout: 5), "the words did not go on the page")
        XCTAssertFalse(el("page.line").exists, "a saved line was left open")
    }

    /// A page that takes no saves still lets go of a line nothing was typed on.
    func testALineOnlyLookedAtCloses() {
        open(["-uitest-readonly"])
        XCTAssertTrue(row(note).waitForExistence(timeout: 5), "the fixture's note is not there")
        row(note).tap()
        XCTAssertTrue(el("page.done").waitForExistence(timeout: 5), "the line did not open")
        el("page.done").tap()
        XCTAssertTrue(el("page.line").waitForNonExistence(timeout: 5), "the line could not be closed")
    }

    /// Home, and the app closed there: the line was never left, and its words are on the page.
    func testWordsAreSavedWhenTheAppIsLeft() {
        open()
        newLine("Note")
        app.typeText("milk and eggs")
        XCUIDevice.shared.press(.home)
        XCTAssertTrue(app.wait(for: .runningBackground, timeout: 10) || app.state == .runningBackgroundSuspended, "the app is still in front")
        open(reset: false)
        XCTAssertTrue(row("milk and eggs").waitForExistence(timeout: 5), "the words went with the app")
    }
}
