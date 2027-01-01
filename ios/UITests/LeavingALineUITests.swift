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
        let key = app.buttons.matching(NSPredicate(format: "label == %@", kind)).firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 8), "no \(kind) key on the page")
        key.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
    }
    private func openPage(of words: String) {
        app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.frame.maxX - 30, dy: row(words).frame.midY)).tap()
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
        openPage(of: "Call mom")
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
        openPage(of: "Meeting at 6pm")
        XCTAssertTrue(el("page.focus").waitForExistence(timeout: 8), "the task's page did not open")
        XCTAssertFalse(el("task.due").exists, "an edited title was read")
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
