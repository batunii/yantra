import XCTest

/// Label colours, and the capture grammar where people actually type: a list's bar, Home's bar,
/// and a subtask on a task's page.
final class LabelsAndCaptureUITests: YantraUITestCase {


    /// One line, everything on it read: the date, the time, the label and the priority come off the
    /// words and onto the task.
    func testALineOnAListIsReadWhole() {
        launch(route: "open:\(Fixture.listId)")
        XCTAssertTrue(captureField.waitForExistence(timeout: 8), "no capture field on the list")
        captureField.tap()
        captureField.typeText("Pick up parcel tomorrow 3pm #errands !High\n")

        let row = el("task.row.Pick up parcel")
        XCTAssertTrue(row.waitForExistence(timeout: 8), "the words were not stripped to a title")
        // A row says a tag by its name alone, inside the one element the row is.
        XCTAssertTrue(row.label.contains("errands"), "the label did not land on the row: \(row.label)")
        app.staticTexts["Pick up parcel"].tap()

        XCTAssertTrue(el("task.due").waitForExistence(timeout: 8), "tomorrow 3pm did not become a due date")
        let due = el("task.due").label
        XCTAssertTrue(due.contains("15:00") || due.contains("3"), "the time was lost: \(due)")
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label == %@", "Priority · High")).firstMatch.exists,
                      "!High did not set the priority")
        XCTAssertTrue(el("task.label.errands").exists, "the label is not on the task page")
    }

    /// Home's New sheet makes a task on the Inbox, with the same grammar.
    func testALineFromHomeLandsOnTheInboxParsed() {
        launch(route: "home")
        tap("tab.create", "no New key on Home")
        let field = app.textFields.firstMatch.exists ? app.textFields.firstMatch : app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 6), "the New sheet has nowhere to type")
        app.typeText("Water the plants friday #home")
        let create = app.buttons["Create task"]
        XCTAssertTrue(create.waitForExistence(timeout: 4), "no Create task key")
        create.tap()

        XCTAssertTrue(el("task.row.Water the plants").waitForExistence(timeout: 8),
                      "the task did not land on the Inbox with its title stripped")
        XCTAssertTrue(el("task.row.Water the plants").label.contains("home"), "the label did not land")
    }

    /// A long press on a label opens its colours and does nothing else. The pill listens for a tap,
    /// which takes the label off, and for a press; the press must not count as both. Nothing is chosen,
    /// so a label put back by choosing a colour cannot hide that it had gone.
    func testALongPressOnALabelLeavesItOnTheTask() {
        launch(route: "open:\(Fixture.listId)")
        XCTAssertTrue(captureField.waitForExistence(timeout: 8))
        captureField.tap()
        captureField.typeText("Hold me #errands\n")
        XCTAssertTrue(app.staticTexts["Hold me"].waitForExistence(timeout: 8))
        app.staticTexts["Hold me"].tap()

        let pill = el("task.label.errands")
        XCTAssertTrue(pill.waitForExistence(timeout: 8), "no label pill on the task page")
        let colour = pill.value as? String
        pill.press(forDuration: 1.0)
        let choice = app.buttons["No colour"]
        XCTAssertTrue(choice.waitForExistence(timeout: 5), "a long press did not open the colours")
        // Above the sheet, which closes it.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.12)).tap()
        XCTAssertTrue(choice.waitForNonExistence(timeout: 5), "the colours did not close")
        XCTAssertTrue(pill.waitForExistence(timeout: 5), "holding the label took it off the task")
        XCTAssertEqual(pill.value as? String, colour, "closing the colours changed the label's")

        launch(route: "open:\(Fixture.listId)", reset: false)
        XCTAssertTrue(app.staticTexts["Hold me"].waitForExistence(timeout: 8))
        XCTAssertTrue(el("task.row.Hold me").label.contains("errands"), "the label was taken off the task on disk")
    }

    /// A long press recolours a label; a tap still takes it off. And the choice outlives the app.
    func testALabelCanBeRecolouredAndMadeNeutral() {
        launch(route: "open:\(Fixture.listId)")
        XCTAssertTrue(captureField.waitForExistence(timeout: 8))
        captureField.tap()
        captureField.typeText("Label me #errands\n")
        XCTAssertTrue(app.staticTexts["Label me"].waitForExistence(timeout: 8))
        app.staticTexts["Label me"].tap()

        let pill = el("task.label.errands")
        XCTAssertTrue(pill.waitForExistence(timeout: 8), "no label pill on the task page")
        let seeded = pill.value as? String
        XCTAssertNotNil(seeded, "the pill does not say what colour it is")

        let target = seeded == "Teal" ? "Plum" : "Teal"
        pill.press(forDuration: 1.0)
        let choice = app.buttons[target]
        XCTAssertTrue(choice.waitForExistence(timeout: 5), "a long press offered no colours")
        choice.tap()
        XCTAssertTrue(el("task.label.errands").waitForExistence(timeout: 5),
                      "recolouring took the label off the task")
        XCTAssertEqual(el("task.label.errands").value as? String, target, "the colour did not change")

        el("task.label.errands").press(forDuration: 1.0)
        XCTAssertTrue(app.buttons["No colour"].waitForExistence(timeout: 5))
        app.buttons["No colour"].tap()
        XCTAssertEqual(el("task.label.errands").value as? String, "No colour", "neutral did not stick")

        // It is in the workspace's label registry, not in the view: back again after a relaunch.
        launch(route: "open:\(Fixture.listId)", reset: false)
        XCTAssertTrue(app.staticTexts["Label me"].waitForExistence(timeout: 8))
        app.staticTexts["Label me"].tap()
        XCTAssertEqual(el("task.label.errands").value as? String, "No colour", "the colour did not survive a relaunch")

        // And a plain tap still does what it did: takes the label off.
        tap("task.label.errands")
        XCTAssertFalse(el("task.label.errands").waitForExistence(timeout: 2), "a tap no longer detaches")
    }

    /// A subtask typed on a task's page is read like capture when its line is left, once
    /// (`NodeRepository.readWrittenLine`, a3b64a4): the day, `!High` and the tag all leave the title.
    /// Until Android did that, they stayed words there and this test said so.
    ///
    /// Typed in one go, this test found that SwiftUI hands quick keystrokes over in batches
    /// (`CaptureParse.labelsClosedByInsertion`), and keys lost behind a finished `#tag`
    /// (`ClosedLabelWords`).
    func testASubtaskIsReadLikeCaptureWhenItsLineIsLeft() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let taskKey = app.buttons.matching(NSPredicate(format: "label == %@", "Task")).firstMatch
        XCTAssertTrue(taskKey.waitForExistence(timeout: 8), "no Task key on the page")
        taskKey.tap()
        // The new line takes the keyboard itself; the first text field on the page is its title.
        XCTAssertTrue(app.textFields["New task"].waitForExistence(timeout: 5)
                        || app.textViews["New task"].exists, "the new subtask has nowhere to type")
        // In one go, at XCUITest's forty keys a second. Run 52642720402 lost " !High" and the Return
        // here when the space after `#pets` rewrote the field; the word now waits for the save
        // (`ClosedLabelWords`).
        app.typeText("Call the vet tomorrow #pets !High\n")

        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "subtask-after-typing"; shot.lifetime = .keepAlways
        add(shot)

        let line = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@", "Call the vet")).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: 5), "the subtask's title is not its words alone")

        // None of it is lost: the subtask's own page carries all three.
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(line.waitForExistence(timeout: 8))
        let frame = line.frame
        app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.frame.maxX - 30, dy: frame.midY)).tap()
        XCTAssertTrue(el("task.label.pets").waitForExistence(timeout: 8), "#pets did not become a label")
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label == %@", "Priority · High")).firstMatch.exists,
                      "!High left the title and is not the priority")
        XCTAssertTrue(el("task.due").label.contains("Tomorrow"), "tomorrow left the title and is not the due day")
    }

    /// Two finished tags and a priority word, typed quickly in one go: both tags become labels and
    /// leave the line, and every key typed after each of them is kept (`ClosedLabelWords`).
    func testTwoTagsTypedQuicklyInOneGoLoseNoKeys() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let taskKey = app.buttons.matching(NSPredicate(format: "label == %@", "Task")).firstMatch
        XCTAssertTrue(taskKey.waitForExistence(timeout: 8), "no Task key on the page")
        taskKey.tap()
        XCTAssertTrue(app.textFields["New task"].waitForExistence(timeout: 5)
                        || app.textViews["New task"].exists, "the new subtask has nowhere to type")
        app.typeText("Feed the cat #pets #home !High tonight\n")

        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "two-tags-after-typing"; shot.lifetime = .keepAlways
        add(shot)

        let line = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@", "Feed the cat")).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: 5), "a key was lost, or a finished #tag stayed in the title")

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(line.waitForExistence(timeout: 8))
        app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.frame.maxX - 30, dy: line.frame.midY)).tap()
        XCTAssertTrue(el("task.label.pets").waitForExistence(timeout: 8), "#pets did not become a label")
        XCTAssertTrue(el("task.label.home").exists, "#home did not become a label")
        // The keys after the tags are on the task too, so none of them was lost.
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label == %@", "Priority · High")).firstMatch.exists, "!High was lost")
        XCTAssertTrue(el("task.due").label.contains("Today"), "tonight was lost")
    }

    /// A finished tag stays in the field for as long as the line is open, and leaves when it is saved.
    ///
    /// It used to leave after a 0.6 s pause. Setting a field's text while it has the keyboard can
    /// replace keys the app has not been shown yet, and no pause is long enough to be sure, so it is
    /// never done: the label is on the task at once, the word goes with the save.
    func testAFinishedTagStaysInTheFieldUntilTheLineIsSaved() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let taskKey = app.buttons.matching(NSPredicate(format: "label == %@", "Task")).firstMatch
        XCTAssertTrue(taskKey.waitForExistence(timeout: 8), "no Task key on the page")
        taskKey.tap()
        XCTAssertTrue(app.textFields["New task"].waitForExistence(timeout: 5)
                        || app.textViews["New task"].exists, "the new subtask has nowhere to type")
        app.typeText("Walk the dog #pets today")
        Thread.sleep(forTimeInterval: 1.5)
        let reading = NSPredicate(format: "value == %@", "Walk the dog #pets today")
        XCTAssertTrue(app.textViews.matching(reading).firstMatch.exists || app.textFields.matching(reading).firstMatch.exists,
                      "the field was rewritten while it was being typed in")

        app.typeText(" soon\n")
        let line = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@", "Walk the dog soon")).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: 5), "the finished #pets did not leave with the save, or a key was lost")
        // "today" is read as the line is left, and not before (the field above still said it).
        app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.frame.maxX - 30, dy: line.frame.midY)).tap()
        XCTAssertTrue(el("task.due").waitForExistence(timeout: 8), "today was lost")
        XCTAssertTrue(el("task.due").label.contains("Today"), "the task is due on another day")
    }

    /// Keys typed after pauses of every length round the old 0.6 s are kept, in order.
    func testKeysAfterAPauseBehindAFinishedTagAreKept() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let taskKey = app.buttons.matching(NSPredicate(format: "label == %@", "Task")).firstMatch
        XCTAssertTrue(taskKey.waitForExistence(timeout: 8), "no Task key on the page")
        taskKey.tap()
        XCTAssertTrue(app.textFields["New task"].waitForExistence(timeout: 5)
                        || app.textViews["New task"].exists, "the new subtask has nowhere to type")
        app.typeText("Walk #pets ")
        for (pause, word) in [(0.45, "one "), (0.5, "two "), (0.55, "three "), (0.6, "four "), (0.65, "five ")] {
            Thread.sleep(forTimeInterval: pause)
            app.typeText(word)
        }
        app.typeText("end\n")
        let line = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@", "Walk one two three four five end")).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: 5), "a key typed after a pause was lost or landed elsewhere")
    }

    /// An event written on a list is on the list — the fixture's Groceries holds two.
    func testEventsOnAListAreOnTheList() {
        launch(route: "open:\(Fixture.listId)")
        XCTAssertTrue(el("event.row.\(Fixture.event)").waitForExistence(timeout: 8), "the event is not on its list")
        XCTAssertTrue(el("event.row.\(Fixture.allDayEvent)").exists, "the all-day event is not on its list")
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "list-with-events"; shot.lifetime = .keepAlways
        add(shot)
        app.staticTexts[Fixture.event].tap()
        XCTAssertTrue(el("nav.back").waitForExistence(timeout: 5), "the event row opened nothing")
    }
}
