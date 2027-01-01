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

    private func reach(_ element: XCUIElement) {
        for _ in 0..<4 where !element.isHittable { app.swipeUp(velocity: .slow) }
    }

    private func waits(_ element: XCUIElement, _ state: String, _ why: String, file: StaticString = #filePath, line: UInt = #line) {
        let met = XCTNSPredicateExpectation(predicate: NSPredicate(format: state), object: element)
        XCTAssertEqual(XCTWaiter.wait(for: [met], timeout: 6), .completed, why, file: file, line: line)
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

    /// A group asked for from a list of another workspace is made there, so the list can go in it.
    func testANewGroupIsMadeInTheListsOwnWorkspace() {
        launch(route: "home", extra: ["-uitest-shared"])
        hold(app.staticTexts["Team jobs"], "the second workspace's list is not on Home")
        app.buttons["Move to group…"].tap()
        let new = app.buttons["New group…"]
        XCTAssertTrue(new.waitForExistence(timeout: 5), "the sheet offers no new group")
        new.tap()
        let ask = app.alerts["New group"]
        XCTAssertTrue(ask.waitForExistence(timeout: 5), "nothing asked for the group's name")
        ask.textFields.firstMatch.typeText("Errands")
        ask.buttons["Create"].tap()
        XCTAssertTrue(ask.waitForNonExistence(timeout: 5))

        hold(app.staticTexts["Team jobs"], "the list is not on Home any more")
        app.buttons["Move to group…"].tap()
        XCTAssertTrue(app.buttons["Errands"].waitForExistence(timeout: 5), "the group is not one this list can go in")
    }

    // MARK: S4

    /// A view that leaves out a workspace this phone does not have says so, above its tasks.
    func testAViewSaysWhichWorkspaceIsNotHere() {
        launch(route: "open:fixture-today", extra: ["-uitest-absent-workspace"])
        let note = el("smart.absent")
        XCTAssertTrue(note.waitForExistence(timeout: 10), "tasks are left out and nothing says so")
        XCTAssertEqual(note.label, "someone/else isn't on this device — tasks from it aren't shown here.")
    }

    /// And one that reads only what is here says nothing.
    func testAViewWithNothingMissingSaysNothing() {
        launch(route: "open:fixture-today")
        XCTAssertTrue(app.staticTexts[Fixture.smartList].waitForExistence(timeout: 10))
        XCTAssertFalse(el("smart.absent").exists)
    }

    // MARK: L3

    /// The four colours by name, Neel chosen, and choosing another marks that one. The system says the
    /// icon has changed, in an alert of its own over the page.
    func testTheAccentIsOneOfFourAndNeelAtFirst() {
        launch(route: "settings")
        let neel = app.buttons["settings.accent.Neel"]
        XCTAssertTrue(neel.waitForExistence(timeout: 8), "no colours in Settings")
        for _ in 0..<12 where !neel.isHittable { app.swipeUp(velocity: .slow) }
        XCTAssertTrue(neel.isHittable, "the colours cannot be scrolled to")
        XCTAssertTrue(neel.isSelected, "a new install does not open in Neel")
        for name in ["Rani", "Panna", "Firozi"] {
            XCTAssertTrue(app.buttons["settings.accent.\(name)"].exists, "no \(name)")
            XCTAssertFalse(app.buttons["settings.accent.\(name)"].isSelected)
        }
        XCTAssertTrue(app.buttons["settings.icon.Day"].isSelected, "a new install does not wear the Day icon")

        app.buttons["settings.accent.Panna"].tap()
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for alert in [app.alerts.firstMatch, system.alerts.firstMatch] where alert.waitForExistence(timeout: 3) {
            alert.buttons.firstMatch.tap()
            break
        }
        waits(app.buttons["settings.accent.Panna"], "isSelected == true", "Panna is not the one chosen")
        XCTAssertFalse(neel.isSelected)
    }

    // MARK: W3

    /// The other way in. Nothing here reaches GitHub: what is typed cannot be a token.
    func testATokenCanBePastedInstead() {
        launch(route: "github")
        let other = app.buttons["Use an access token instead"]
        XCTAssertTrue(other.waitForExistence(timeout: 10), "no other way in")
        reach(other)
        other.tap()
        let field = app.secureTextFields["signin.token"]
        XCTAssertTrue(field.waitForExistence(timeout: 4), "the field is not a secure one")
        let connect = app.buttons["Connect"]
        XCTAssertFalse(connect.isEnabled, "Connect with nothing to connect with")
        reach(field)
        field.tap()
        field.typeText("not a token")
        waits(connect, "isEnabled == true", "a token typed, and still no Connect")
        XCTAssertFalse((field.value as? String ?? "").contains("token"), "what was typed can be read")
        field.typeText("\n")
        let why = app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH %@", "That is not a token")).firstMatch
        XCTAssertTrue(why.waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["Sign out"].exists)
    }

    // MARK: W4

    /// Opened by its key, left by a touch, and the session goes on. Whether the phone then sleeps, and is as
    /// bright as it was, only a phone can say.
    func testTheAlwaysOnViewOpensAndLeavesWithATouch() {
        launch(route: "start:\(Fixture.plainTaskId):1500")
        // So that the question about notifications, if iOS asks it, is answered.
        app.tap()
        let key = app.buttons["Always-on view"]
        XCTAssertTrue(key.waitForExistence(timeout: 10), "a running session offers no always-on view")
        key.tap()
        let ambient = el("focus.ambient")
        XCTAssertTrue(ambient.waitForExistence(timeout: 5), "it did not open")
        XCTAssertEqual(ambient.label, "Always-on focus view. Tap to return.")
        XCTAssertTrue((ambient.value as? String ?? "").contains("min"), "VoiceOver is not told the time")
        ambient.tap()
        XCTAssertTrue(ambient.waitForNonExistence(timeout: 5), "a touch did not leave")
        XCTAssertTrue(el("focus.playpause").waitForExistence(timeout: 4), "the session did not go on")
    }

    /// Nothing is running, so there is nothing to watch.
    func testNoSessionNoAlwaysOnView() {
        launch(route: "focus:\(Fixture.plainTaskId)")
        XCTAssertTrue(app.buttons["Just start the clock"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.buttons["Always-on view"].exists)
    }
}
