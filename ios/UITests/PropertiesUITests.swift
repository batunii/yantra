import XCTest

/// A task's properties: the pills on its page and the sheet for one of its lines (PropertyPills.kt,
/// PropertySheet.kt). Which comes first and what each says is pinned by `TaskPropertyTests` in the core.
final class PropertiesUITests: YantraUITestCase {

    private func words(_ said: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    private func priority(_ said: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    func testADeadlineIsSetAndCleared() {
        launch(route: "open:\(Fixture.plainTaskId)")
        tap("task.deadline.add", "no way to give the task a deadline")
        tap("deadline.set", "the deadline sheet did not open")
        let pill = el("task.deadline")
        XCTAssertTrue(pill.waitForExistence(timeout: 8), "the task has no deadline")
        XCTAssertEqual(pill.label, "Deadline · Due today")

        // In the file, and not only on the screen.
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(pill.waitForExistence(timeout: 8), "the deadline was not saved")
        pill.tap()
        XCTAssertTrue(app.buttons["Change date…"].waitForExistence(timeout: 5), "the pill opened no menu")
        app.buttons["Clear"].tap()
        XCTAssertTrue(el("task.deadline.add").waitForExistence(timeout: 8), "the deadline was not cleared")
        XCTAssertFalse(pill.exists, "a cleared deadline is still shown")
    }

    func testAPriorityIsChosenAndNotSteppedTo() {
        launch(route: "open:\(Fixture.plainTaskId)")
        tapKey("+ Priority")
        XCTAssertTrue(app.buttons["Low"].waitForExistence(timeout: 5), "no priorities to choose from")
        app.buttons["Low"].tap()
        XCTAssertTrue(priority("Priority · Low").waitForExistence(timeout: 8), "the priority was not set")
    }

    /// The line being written is saved before its task is changed, and what the sheet sets is the line's.
    func testTheSheetForALineOfThePage() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let line = words(Fixture.subtask)
        XCTAssertTrue(line.waitForExistence(timeout: 8))
        line.tap()
        let field = el("page.line")
        XCTAssertTrue(field.waitForExistence(timeout: 5), "the line did not open")
        app.typeText(" now")
        let typed: String = field.value as? String ?? ""
        XCTAssertTrue(typed.contains(" now"), "nothing was typed: \(typed)")

        tapKey("Props")
        XCTAssertTrue(app.staticTexts["Properties"].waitForExistence(timeout: 8), "the sheet did not open")
        tap("props.priority.High", "no priority to choose")
        tap("props.deadline", "no deadline to set")
        tap("deadline.set", "the deadline sheet did not open")
        XCTAssertTrue(el("props.deadline.clear").waitForExistence(timeout: 8), "the deadline was not set")
        XCTAssertTrue(el("props.priority.High").isSelected, "the priority is not shown as chosen")
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "property-sheet"; shot.lifetime = .keepAlways
        add(shot)

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        openPage(ofLine: typed)
        XCTAssertTrue(priority("Priority · High").waitForExistence(timeout: 8), "the line's task has no priority")
        XCTAssertEqual(el("task.deadline").label, "Deadline · Due today")
    }
}
