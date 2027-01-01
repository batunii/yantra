import XCTest

/// The smaller things Android had and this app did not: filing a list in a group, the four accents, the
/// workspaces a view cannot reach, a pasted token, and the always-on focus view.
final class SmallerGapsUITests: YantraUITestCase {

    /// Long-presses a row of Home, scrolled to first if the bar is over it.
    private func hold(_ row: XCUIElement, _ why: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(row.waitForExistence(timeout: 8), why, file: file, line: line)
        for _ in 0..<4 where !row.isHittable { app.swipeUp(velocity: .slow) }
        XCTAssertTrue(row.isHittable, "\(why) within reach", file: file, line: line)
        row.press(forDuration: 1.0)
    }

    // MARK: H5

    /// The list's menu is Android's, and "Move to group…" files it: the same menu then says it is in one.
    func testAListIsMovedIntoAGroupAndOutAgain() {
        launch(route: "home")
        hold(app.staticTexts[Fixture.secondList], "no \(Fixture.secondList) on Home")
        let move = app.buttons["Move to group…"]
        XCTAssertTrue(move.waitForExistence(timeout: 5), "the list's menu offers no group")
        move.tap()

        let top = app.buttons["Top level (no group)"]
        XCTAssertTrue(top.waitForExistence(timeout: 5), "the sheet did not open")
        XCTAssertTrue(top.isSelected, "the place it is in now is not marked")
        app.buttons[Fixture.group].tap()
        XCTAssertTrue(top.waitForNonExistence(timeout: 5), "choosing a group did not close the sheet")

        hold(app.staticTexts[Fixture.secondList], "the list is not on Home after the move")
        let again = app.buttons["Move to another group…"]
        XCTAssertTrue(again.waitForExistence(timeout: 5), "the list is not in the group")
        again.tap()
        XCTAssertTrue(top.waitForExistence(timeout: 5))
        XCTAssertFalse(top.isSelected)
        top.tap()
        XCTAssertTrue(top.waitForNonExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts[Fixture.secondList].waitForExistence(timeout: 5), "the list is gone")
    }

    /// "New group…" asks for a name once the sheet has gone, and makes the group.
    func testTheMoveSheetMakesAGroup() {
        launch(route: "home")
        hold(app.staticTexts[Fixture.secondList], "no \(Fixture.secondList) on Home")
        app.buttons["Move to group…"].tap()
        let new = app.buttons["New group…"]
        XCTAssertTrue(new.waitForExistence(timeout: 5), "the sheet offers no new group")
        new.tap()
        let ask = app.alerts["New group"]
        XCTAssertTrue(ask.waitForExistence(timeout: 5), "nothing asked for the group's name")
        ask.textFields.firstMatch.typeText("Errands")
        ask.buttons["Create"].tap()
        XCTAssertTrue(el("home.group.Errands").waitForExistence(timeout: 5), "the group is not on Home")
    }
}
