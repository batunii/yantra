import XCTest

/// Making a link on a page's line, and the links a page has (LinkSuggestions.kt, `LinkedRow`).
final class PageLinksUITests: YantraUITestCase {

    private var field: XCUIElement { el("page.line") }
    private var said: String { field.value as? String ?? "" }

    private func waitFor(_ format: String, _ value: String, _ message: String, file: StaticString = #filePath, line: UInt = #line) {
        let done = expectation(for: NSPredicate(format: format, value), evaluatedWith: field)
        XCTAssertEqual(XCTWaiter.wait(for: [done], timeout: 5), .completed, "\(message); the line says \(said)", file: file, line: line)
    }

    func testALinkIsMadeOnALineAndOneBackspaceTakesIt() {
        launch(route: "open:\(Fixture.plainTaskId)")
        tapKey("Note")
        XCTAssertTrue(field.waitForExistence(timeout: 5), "no line to write on")
        app.typeText("See [[Zzz")
        XCTAssertTrue(app.staticTexts["Nothing called \u{201C}Zzz\u{201D} to link to"].waitForExistence(timeout: 5),
                      "the strip does not say that nothing matches")
        app.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 3) + "Timed")
        let chip = el("link.suggestion.\(Fixture.todayTask)")
        XCTAssertTrue(chip.waitForExistence(timeout: 5), "the task was not offered")
        chip.tap()
        waitFor("value MATCHES %@", "See \\[\\[\(Fixture.todayTask)\\|\\^.+\\]\\]", "no link was written")
        XCTAssertTrue(chip.waitForNonExistence(timeout: 5), "the strip is still open on a finished link")

        // The link is one thing to see, and one thing to delete.
        app.typeText("x" + XCUIKeyboardKey.delete.rawValue)
        waitFor("value ENDSWITH %@", "]]", "the letter after the link was not deleted")
        app.typeText(XCUIKeyboardKey.delete.rawValue)
        waitFor("value BEGINSWITH %@", "See", "the words before the link went too")
        waitFor("NOT (value CONTAINS %@)", "[", "half a link was left")
    }

    func testThePageSaysWhereItPoints() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let chip = el("linked.\(Fixture.overdueTask)")
        XCTAssertTrue(chip.waitForExistence(timeout: 8), "the page does not say what it links to")
        chip.tap()
        let title = app.textFields.matching(NSPredicate(format: "value == %@", Fixture.overdueTask)).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: 8), "the chip did not go to its task")
    }
}
