import XCTest

/// Behaviour the screens review found no test for: the focus screen's two questions, the calendar
/// picker's tick, and the gestures — a row's swipe, its cancel and its edge, the back swipe from
/// the root, and a double tap on Back.
///
/// Gesture tests on the simulator prove the wiring, not the feel: its synthetic drags are not a
/// hand (CLAUDE.md §3), so what a person does with a thumb is still checked on a phone.
final class FocusQuestionsUITests: YantraUITestCase {

    /// Stopping before anything is worth keeping asks first, and "Keep going" keeps the clock.
    func testStoppingTooSoonAsksFirst() {
        let app = launch(route: "start:\(Fixture.plainTaskId):1500")
        app.tap()
        let finish = app.buttons["Finish"]
        assertExists(finish, "the running session has no Finish key")
        finish.tap()
        let alert = app.alerts["Too short to record"]
        assertExists(alert, "stopping straight away did not ask first")
        alert.buttons["Keep going"].tap()
        XCTAssertTrue(alert.waitForNonExistence(timeout: 4))
        assertExists(el("focus.playpause"), "Keep going did not keep the session")
    }

    /// Starting a second task while one has the clock says whose it is and offers Android's
    /// "Switch here" (not "SWITCH HERE") or leaving it running.
    func testStartingASecondSessionAsksToSwitch() {
        let app = launch(route: "start:\(Fixture.plainTaskId):1500")
        app.tap()
        assertExists(el("focus.playpause"), "the first session never started")

        // The session lives in the shared defaults, so a relaunch without a reset still has it.
        let again = launch(route: "focus:fixture-overdue", reset: false)
        let start = again.buttons["Focus for 25 min"]
        assertExists(start, "the setup for the second task never appeared")
        start.tap()
        let alert = again.alerts["A focus is already running"]
        assertExists(alert, "starting a second session did not ask")
        XCTAssertTrue(alert.buttons["Switch here"].exists, "the switch key is not Android's words")
        alert.buttons["Leave it running"].tap()
        XCTAssertTrue(alert.waitForNonExistence(timeout: 4))
    }
}

final class CalendarPickerUITests: YantraUITestCase {

    /// A tick in "Which ones" changes when tapped and changes back — it used to write a static
    /// nothing redrew, so the tick stayed and a second tap silently re-added the calendar.
    func testTickingACalendarOffAndOnShowsEachTime() throws {
        let app = launch(route: "settings")
        let toggle = app.switches["Show my calendars"]
        var swipes = 0
        while !toggle.exists, swipes < 5 { app.swipeUp(); swipes += 1 }
        assertExists(toggle, "the calendar switch is missing")
        toggle.tap()
        app.tap()   // lets the permission monitor answer the system alert
        let which = app.staticTexts["Which ones"]
        guard which.waitForExistence(timeout: 10) else {
            throw XCTSkip("no calendar access or no calendars on this simulator")
        }
        let row = app.descendants(matching: .any)
            .matching(NSPredicate(format: "identifier BEGINSWITH 'settings.calendar.'")).firstMatch
        assertExists(row, "no calendar rows under Which ones")
        XCTAssertTrue(row.isSelected, "with no choice made, every calendar starts ticked")
        row.tap()
        XCTAssertTrue(waitUntil { !row.isSelected }, "the tick did not go when the row was tapped")
        row.tap()
        XCTAssertTrue(waitUntil { row.isSelected }, "the tick did not come back on the second tap")
    }

    private func waitUntil(_ timeout: TimeInterval = 4, _ check: () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline { if check() { return true }; usleep(150_000) }
        return check()
    }
}

final class GestureUITests: YantraUITestCase {

    private func check(_ title: String) -> XCUIElement { el("task.check.\(title)") }

    private func isStarted(_ title: String) -> Bool { (check(title).value as? String) == "in progress" }

    /// Drags across the row from a point `dx` of the way along it, `distance` points to the right.
    private func drag(_ title: String, from dx: CGFloat = 0.3, distance: CGFloat) {
        let row = el("task.row.\(title)")
        assertExists(row, "no row called \(title)")
        let start = row.coordinate(withNormalizedOffset: CGVector(dx: dx, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: start.withOffset(CGVector(dx: distance, dy: 0)))
    }

    /// Past the commit point the task is started; the glyph says so as a value.
    func testASwipeRightStartsATask() {
        launch(route: "open:\(Fixture.listId)")
        assertExists(check(Fixture.plainTask), "the list did not come up")
        XCTAssertFalse(isStarted(Fixture.plainTask))
        drag(Fixture.plainTask, distance: 170)
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline, !isStarted(Fixture.plainTask) { usleep(150_000) }
        XCTAssertTrue(isStarted(Fixture.plainTask), "a full swipe did not start the task")
    }

    /// Short of the commit point nothing is written, and the row comes back.
    func testAShortSwipeChangesNothing() {
        launch(route: "open:\(Fixture.listId)")
        assertExists(check(Fixture.plainTask), "the list did not come up")
        drag(Fixture.plainTask, distance: 30)
        sleep(1)
        XCTAssertFalse(isStarted(Fixture.plainTask), "a swipe short of the commit point started the task")
    }

    /// A drag from the screen's left edge is the back swipe, never the row's.
    func testASwipeFromTheEdgeDoesNotStartTheTask() {
        let app = launch(route: "open:\(Fixture.listId)")
        let row = el("task.row.\(Fixture.plainTask)")
        assertExists(row, "the list did not come up")
        let window = app.windows.firstMatch
        let y = row.frame.midY / max(window.frame.height, 1)
        let edge = window.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: y)).withOffset(CGVector(dx: 3, dy: 0))
        edge.press(forDuration: 0.05, thenDragTo: edge.withOffset(CGVector(dx: 220, dy: 0)))
        sleep(1)
        XCTAssertEqual(app.state, .runningForeground)
        // Whether the screen went back or not, the task was not touched: look at the file.
        launch(route: "open:\(Fixture.listId)", reset: false)
        assertExists(check(Fixture.plainTask), "the list did not come back")
        XCTAssertFalse(isStarted(Fixture.plainTask), "an edge swipe started the task")
    }

    /// Home is the root: a back swipe there has nothing to go to and must not wedge the stack.
    func testABackSwipeOnHomeLeavesHomeWorking() {
        let app = launch(route: "home")
        let list = app.staticTexts[Fixture.list]
        assertExists(list, "Home did not come up")
        let edge = app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
            .withOffset(CGVector(dx: 3, dy: 0))
        edge.press(forDuration: 0.05, thenDragTo: edge.withOffset(CGVector(dx: 250, dy: 0)))
        XCTAssertEqual(app.state, .runningForeground, "a back swipe on Home brought the app down")
        list.tap()
        assertExists(el("nav.back"), "after a back swipe on Home, a list no longer opens")
    }

    /// Two quick taps on Back go back once and do not crash on an empty path.
    func testADoubleTapOnBackGoesBackOnce() {
        let app = launch(route: "settings")
        let back = app.buttons["Back"]
        assertExists(back, "settings has no Back key VoiceOver can name")
        back.doubleTap()
        XCTAssertEqual(app.state, .runningForeground, "a double tap on Back brought the app down")
        assertExists(app.staticTexts[Fixture.list], "a double tap on Back did not land on Home")
    }
}
