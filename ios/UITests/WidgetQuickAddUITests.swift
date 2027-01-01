import XCTest

/// **A list widget's "+" adds to that list** — `yantra://quickadd/<list>`, as Android's list widget
/// opens QuickAdd on its own node. The id used to be ignored, so the task went to the Inbox.
final class WidgetQuickAddUITests: YantraUITestCase {

    func testTheWidgetsPlusFilesTheTaskInItsOwnList() {
        let app = launch(route: "home")
        // Through the system, as a widget's tap arrives: to the running app. `app.open(url)`
        // relaunched the app on the simulator and the link never reached it (no "link" line in
        // the app's diagnostics, two runs).
        XCUIDevice.shared.system.open(URL(string: "yantra://quickadd/\(Fixture.listId)")!)
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        if springboard.buttons["Open"].waitForExistence(timeout: 3) { springboard.buttons["Open"].tap() }
        let field = app.textFields["New task"]
        XCTAssertTrue(field.waitForExistence(timeout: 8), "the quick add sheet did not open")
        field.tap()
        field.typeText("Oat milk from the widget")
        app.buttons["Create task"].tap()
        // It lands where it was added, and the page it lands on is that list.
        XCTAssertTrue(app.staticTexts["Oat milk from the widget"].waitForExistence(timeout: 8),
                      "the new task is not on the list the widget belongs to")
        XCTAssertTrue(app.staticTexts[Fixture.list].exists, "quick add from the list's widget did not open that list")
    }

    /// The widget tapped again with a task half typed: the sheet stays, and so do the words.
    func testASecondLinkDoesNotThrowAwayAHalfTypedTask() {
        let app = launch(route: "home")
        open("yantra://quickadd/\(Fixture.listId)")
        let field = app.textFields["New task"]
        XCTAssertTrue(field.waitForExistence(timeout: 8), "the quick add sheet did not open")
        field.tap()
        field.typeText("Half a tho")
        // Another list's, so that the task says which of the two links the sheet belongs to.
        open("yantra://quickadd/fixture-work")
        // And one that does something while the sheet is up: links come in order by one way, so its page
        // being there at the end says the one before it came too, and was not merely lost.
        open("yantra://open/\(Fixture.plainTaskId)")
        // Long enough for a sheet to have gone and another come.
        Thread.sleep(forTimeInterval: 2)
        let typed = app.textFields.matching(NSPredicate(format: "value == %@", "Half a tho")).firstMatch
        XCTAssertTrue(typed.exists, "the second link replaced the sheet and the words with it")

        // Still the first link's sheet: the task is filed in that list.
        app.buttons["Create task"].tap()
        XCTAssertTrue(app.staticTexts["Half a tho"].waitForExistence(timeout: 8), "the task was not made")
        XCTAssertTrue(app.staticTexts[Fixture.list].exists, "the task went to the second link's list")
        el("nav.back").tap()
        XCTAssertTrue(el("picture.open.fixture-image").waitForExistence(timeout: 8),
                      "no link reached the app while the sheet was open, so this test shows nothing")
    }

    private func open(_ link: String) {
        XCUIDevice.shared.system.open(URL(string: link)!)
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        if springboard.buttons["Open"].waitForExistence(timeout: 3) { springboard.buttons["Open"].tap() }
    }
}
