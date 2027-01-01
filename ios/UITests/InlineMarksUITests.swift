import XCTest

/// Emphasis, marks and links in the line being written (InlineText.kt). Which letters are hidden, and
/// that none is changed, is pinned by `InlineLookTests` in the core; here, that the field obeys.
final class InlineMarksUITests: YantraUITestCase {

    private let note = "Some notes on this task."

    private func words(_ said: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    private var field: XCUIElement { el("page.line") }

    private func waitFor(_ text: String, _ message: String, file: StaticString = #filePath, line: UInt = #line) {
        let said = expectation(for: NSPredicate(format: "value == %@", text), evaluatedWith: field)
        XCTAssertEqual(XCTWaiter.wait(for: [said], timeout: 5), .completed,
                       "\(message); the line says \(field.value as? String ?? "nothing")", file: file, line: line)
    }

    private func open(_ said: String) {
        words(said).tap()
        XCTAssertTrue(field.waitForExistence(timeout: 5), "the line did not open")
    }

    private func selectTheFirstWord() {
        field.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: 14, dy: 0)).doubleTap()
        XCTAssertTrue(app.buttons["Whole page"].waitForExistence(timeout: 5), "no word is selected")
    }

    func testWordsAreMarkedAndTheMarkTakenOff() {
        launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertTrue(words(note).waitForExistence(timeout: 8))
        open(note)
        XCTAssertFalse(app.buttons["Highlight"].exists, "offered with nothing selected")
        selectTheFirstWord()

        let highlight = app.buttons["Highlight"], underline = app.buttons["Underline"]
        XCTAssertFalse(highlight.isSelected)
        highlight.tap()
        waitFor("==Some== notes on this task.", "the word was not highlighted")
        XCTAssertTrue(highlight.isSelected, "the key does not say the words are highlighted")
        // Still selected, for a second mark.
        underline.tap()
        waitFor("==<u>Some</u>== notes on this task.", "the word was not underlined as well")
        highlight.tap()
        waitFor("<u>Some</u> notes on this task.", "the highlight was not taken off")

        el("page.done").tap()
        XCTAssertTrue(field.waitForNonExistence(timeout: 5))
        XCTAssertTrue(words(note).waitForExistence(timeout: 5), "the marks show on a line nobody is writing on")

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(words(note).waitForExistence(timeout: 8))
        open(note)
        waitFor("<u>Some</u> notes on this task.", "the file does not have the mark")
    }

    /// A title is shown in places that can draw nothing, so it has no marks.
    func testATitleIsNotMarked() {
        launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertTrue(words(Fixture.subtask).waitForExistence(timeout: 8))
        open(Fixture.subtask)
        field.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: 40, dy: 0)).doubleTap()
        XCTAssertTrue(app.buttons["Whole page"].waitForExistence(timeout: 5), "no word is selected")
        XCTAssertFalse(app.buttons["Highlight"].exists, "a title was offered a mark")
    }

    /// In an open line a link is its name, and a tap on it goes there.
    func testALinkInTheOpenLineIsFollowed() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let end = words(" first.")
        XCTAssertTrue(end.waitForExistence(timeout: 8), "the line with the link is not on the page")
        end.tap()
        XCTAssertTrue(field.waitForExistence(timeout: 5), "the line did not open")
        XCTAssertTrue((field.value as? String ?? "").contains("|^"), "opening the line changed what it says")
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "link-in-open-line"; shot.lifetime = .keepAlways
        add(shot)
        // "Follow " and then the name.
        field.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: 100, dy: 0)).tap()
        let title = app.textFields.matching(NSPredicate(format: "value == %@", Fixture.overdueTask)).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: 8), "the link did not go to its task")
    }
}
