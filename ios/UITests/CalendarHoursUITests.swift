import XCTest

/// The day's hours as something a hand works on: blocks that are moved and pulled, ranges that are
/// marked, and pages that are turned.
///
/// Tomorrow, mostly, and not today: today opens on the hour it is, so what is on screen would depend
/// on when the suite runs. Tomorrow always opens at seven, with the fixture's nine o'clock task two
/// hours down and nothing else on it.
final class CalendarHoursUITests: YantraUITestCase {

    private let warned = Fixture.warnedTask

    private var heading: XCUIElement { app.staticTexts["calendar.heading"] }

    /// The calendar on tomorrow, by the heading's own swipe, with the nine o'clock block on screen.
    private func openTomorrow() {
        launch(route: "calendar", extra: ["-calmode", "day"])
        XCTAssertTrue(heading.waitForExistence(timeout: 8), "the calendar never appeared")
        heading.swipeLeft()
        waitFor(heading, "label BEGINSWITH 'Tomorrow'", "the heading's swipe did not go to tomorrow")
        XCTAssertTrue(block.waitForExistence(timeout: 8), "\(warned) is not on tomorrow's hours")
        let timeline = app.scrollViews["calendar.timeline"]
        for _ in 0..<6 where !block.isHittable { timeline.swipeUp(velocity: .slow) }
        XCTAssertTrue(block.isHittable, "\(warned) cannot be scrolled to")
        expectHours("9:00", "9:20", "the block does not start where the fixture put it")
    }

    private var block: XCUIElement {
        app.buttons.matching(NSPredicate(format: "label == %@", warned)).firstMatch
    }

    private func waitFor(_ what: XCUIElement, _ format: String, _ message: String,
                         file: StaticString = #filePath, line: UInt = #line) {
        let wait = expectation(for: NSPredicate(format: format), evaluatedWith: what)
        let result = XCTWaiter().wait(for: [wait], timeout: 8)
        XCTAssertEqual(result, .completed, "\(message): \(what.exists ? what.debugDescription : "it is not there")",
                       file: file, line: line)
    }

    /// The hours a block says it has, once the file and the index agree: what is drawn under a finger
    /// is not what this reads.
    private func expectHours(_ from: String, _ to: String, _ message: String,
                             file: StaticString = #filePath, line: UInt = #line) {
        waitFor(block, "value CONTAINS '\(from)' AND value CONTAINS '\(to)'", message, file: file, line: line)
    }

    /// A point on the day, so many points from the middle of something on it.
    private func drag(_ what: XCUIElement, by points: CGFloat, after hold: TimeInterval) {
        let from = what.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        let to = from.withOffset(CGVector(dx: 0, dy: points))
        from.press(forDuration: hold, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.3)
    }

    // MARK: moving and pulling

    /// Held and carried an hour down. An hour is sixty points until somebody pinches it.
    func testABlockIsHeldAndMoved() {
        openTomorrow()
        drag(block, by: 60, after: 0.8)
        expectHours("10:00", "10:20", "the block did not move an hour")
        XCTAssertTrue(heading.exists, "letting go of the block opened it")
    }

    /// A hold that goes nowhere picks the block out, and opens nothing; its end then pulls at once.
    func testAHoldPicksABlockOutAndItsEndPulls() {
        openTomorrow()
        XCTAssertFalse(el("calendar.grip.bottom").exists, "a block has handles before it was picked out")
        block.press(forDuration: 0.8)
        let grip = el("calendar.grip.bottom")
        XCTAssertTrue(grip.waitForExistence(timeout: 5), "holding a block did not pick it out")
        XCTAssertTrue(heading.exists, "holding a block opened it")
        drag(grip, by: 40, after: 0.05)
        expectHours("9:00", "10:00", "pulling the end did not make the block longer")
    }

    /// A tap is still a tap.
    func testATapOnABlockStillOpensIt() {
        openTomorrow()
        block.tap()
        let title = app.textFields.matching(NSPredicate(format: "value == %@", warned)).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: 8), "tapping \(warned) did not open its page")
    }

    // MARK: marking a range

    /// Holds bare hours two hours under the nine o'clock block and draws an hour and a half out of
    /// them: the press takes a quarter at once, and the finger adds the rest.
    private func markARange() {
        openTomorrow()
        let from = block.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0)).withOffset(CGVector(dx: 0, dy: 120))
        from.press(forDuration: 0.8, thenDragTo: from.withOffset(CGVector(dx: 0, dy: 75)),
                   withVelocity: .slow, thenHoldForDuration: 0.3)
        XCTAssertTrue(app.staticTexts["What is this time for?"].waitForExistence(timeout: 8),
                      "marking a range did not ask what goes in it")
        waitFor(app.staticTexts["calendar.range"], "label CONTAINS '11:00' AND label CONTAINS '12:30'",
                "the range is not the one that was marked")
    }

    func testAMarkedRangeIsGivenToATask() {
        markARange()
        let undated = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Undated'")).firstMatch
        XCTAssertTrue(undated.waitForExistence(timeout: 5), "the tray is not in the question")
        undated.tap()
        let task = app.buttons.matching(NSPredicate(format: "label == %@", Fixture.plainTask)).firstMatch
        XCTAssertTrue(task.waitForExistence(timeout: 5), "\(Fixture.plainTask) is not on the Undated shelf")
        for _ in 0..<6 where !task.isHittable { app.swipeUp(velocity: .slow) }
        task.tap()
        let gone = app.staticTexts["What is this time for?"].waitForNonExistence(timeout: 8)
        XCTAssertTrue(gone, "the question stayed up after it was answered")
        let sitting = app.buttons.matching(NSPredicate(format: "label == %@ AND value CONTAINS '11:00'",
                                                       Fixture.plainTask)).firstMatch
        waitFor(sitting, "exists == true AND value CONTAINS '12:30'", "the time was not set aside for the task")
    }

    func testAMarkedRangeCanBeAnEventInstead() {
        markARange()
        app.buttons["Something else — make an event"].tap()
        XCTAssertTrue(app.navigationBars["New event"].waitForExistence(timeout: 8), "the event sheet did not open")
    }
}
