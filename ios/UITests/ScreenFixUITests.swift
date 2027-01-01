import XCTest

/// The screen half of the fixes from the review of the iPhone screens
/// (`reviews/yantra/fable-ios-screens.md`). Written on Linux, where they cannot run: the simulator
/// job on GitHub is their first run.
final class ScreenFixUITests: YantraUITestCase {

    /// The type bar's Delete, brought into reach. It is the bar's last key, past the right edge of
    /// a phone (x 860 on a 393-point screen in the first run), so it is scrolled to as a thumb
    /// would: a drag along the bar, away from the screen's edge so it is not a back swipe.
    private func deleteKey() -> XCUIElement {
        let delete = app.buttons["Delete"]
        XCTAssertTrue(delete.waitForExistence(timeout: 5), "no Delete on the type bar with a line open")
        // By its frame: asking `isHittable` of a key off the screen fails the test outright.
        func inReach() -> Bool { delete.frame.minX >= 0 && delete.frame.maxX <= app.frame.maxX }
        var drags = 0
        while !inReach(), drags < 4 {
            let start = app.coordinate(withNormalizedOffset: .zero)
                .withOffset(CGVector(dx: app.frame.width * 0.8, dy: delete.frame.midY))
            start.press(forDuration: 0.05, thenDragTo: start.withOffset(CGVector(dx: -app.frame.width * 0.6, dy: 0)))
            drags += 1
        }
        XCTAssertTrue(inReach(), "Delete could not be scrolled into reach on the type bar: \(delete.frame)")
        return delete
    }

    /// F6: the round keys and the "more" menu said only "button".
    func testTheTaskPageKeysHaveNames() {
        _ = launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertTrue(app.buttons["Back"].waitForExistence(timeout: 8), "the back key has no name")
        XCTAssertTrue(app.buttons["Focus"].exists, "the focus key has no name")
        XCTAssertTrue(app.buttons["More"].exists, "the more menu has no name")
        XCTAssertTrue(app.buttons["Open task"].exists, "the open-task chevron on a subtask has no name")
    }

    /// F4: Delete on a line that takes nothing with it is one tap, as on Android.
    func testDeletingALineWithNothingUnderItIsOneTap() {
        _ = launch(route: "open:\(Fixture.plainTaskId)")
        // A closed line is a button holding its words, not a bare text.
        let line = shelf(Fixture.subtask)
        XCTAssertTrue(line.waitForExistence(timeout: 8), "no subtask on the page")
        line.tap()
        deleteKey().tap()
        XCTAssertFalse(app.alerts.firstMatch.waitForExistence(timeout: 2), "a line with an empty page was asked about")
        XCTAssertTrue(shelf(Fixture.subtask).waitForNonExistence(timeout: 5), "the line was not deleted")
    }

    /// F4: a task line whose page holds something is asked about before Delete takes it.
    func testDeletingATaskLineWithAPageAsksFirst() {
        _ = launch(route: "open:\(Fixture.plainTaskId)")
        // Give the subtask a page with a note on it.
        let open = app.buttons["Open task"]
        XCTAssertTrue(open.waitForExistence(timeout: 8), "no way into the subtask")
        open.tap()
        let write = shelf("Write something…")
        XCTAssertTrue(write.waitForExistence(timeout: 5), "the subtask's page did not open empty")
        write.tap()
        app.typeText("a note under it")
        app.buttons["Back"].tap()

        let line = shelf(Fixture.subtask)
        XCTAssertTrue(line.waitForExistence(timeout: 8), "back on the page, no subtask")
        line.tap()
        deleteKey().tap()
        let ask = app.alerts["Delete this task and its page?"]
        XCTAssertTrue(ask.waitForExistence(timeout: 5), "a task with a page was deleted without asking")
        ask.buttons["Keep it"].tap()
        XCTAssertTrue(app.descendants(matching: .any)
            .matching(NSPredicate(format: "value == %@ OR label == %@", Fixture.subtask, Fixture.subtask))
            .firstMatch.exists, "Keep it deleted it anyway")
    }

    /// F14: the keyboard's Done with "smart list" on goes to the builder, as the key does.
    func testDoneWithTheSmartToggleOnOpensTheBuilder() {
        _ = launch(route: "home")
        tap("tab.create", "no New key on Home")
        let list = app.buttons["List"]
        XCTAssertTrue(list.waitForExistence(timeout: 5), "no List kind in the create sheet")
        list.tap()
        // On the switch itself: a tap in the middle of a Toggle's row lands on its words, which
        // do not flip it (the first run's recording: the switch stayed off).
        let smart = app.switches.firstMatch
        XCTAssertTrue(smart.waitForExistence(timeout: 5), "no smart list switch")
        smart.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        XCTAssertEqual(smart.value as? String, "1", "the smart list switch did not turn on")
        app.textFields.firstMatch.tap()
        app.typeText("Due soon\n")
        assertExists(el("smart.more"), "Done made a plain list instead of opening the builder")
        // A new rule has every common question on the page, unasked, and no set to choose between.
        assertExists(el("smart.add.When"), "the builder does not offer When")
        XCTAssertFalse(el("smart.addTo.0").exists, "a rule of one set was drawn as several")
    }

    /// F30: a list is renamed and deleted from its row, as on Android.
    func testAListIsRenamedAndDeletedFromHome() {
        _ = launch(route: "home")
        let row = app.staticTexts[Fixture.secondList]
        XCTAssertTrue(row.waitForExistence(timeout: 8), "no \(Fixture.secondList) on Home")
        row.press(forDuration: 1.0)
        let rename = app.buttons["Rename…"]
        XCTAssertTrue(rename.waitForExistence(timeout: 5), "the list's menu offers no Rename")
        rename.tap()
        let field = app.alerts["Rename"].textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5), "no field to rename in")
        // Cleared with the delete key: the edit menu's Select All sits over the app's own alert,
        // and XCTest took that alert for an interruption and cancelled it.
        let old = (field.value as? String) ?? ""
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: max(old.count, 1) + 2) + "Office")
        app.alerts["Rename"].buttons["Rename"].tap()
        XCTAssertTrue(app.staticTexts["Office"].waitForExistence(timeout: 5), "the new name is not on Home")

        app.staticTexts["Office"].press(forDuration: 1.0)
        app.buttons["Delete…"].tap()
        let ask = app.alerts.firstMatch
        XCTAssertTrue(ask.waitForExistence(timeout: 5), "deleting a list did not ask")
        XCTAssertTrue(ask.staticTexts["The list and everything inside it will be deleted."].exists, "not Android's words")
        ask.buttons["Delete"].tap()
        XCTAssertTrue(app.staticTexts["Office"].waitForNonExistence(timeout: 5), "the list is still on Home")
    }

    /// F30: deleting a group keeps its lists.
    func testDeletingAGroupKeepsItsLists() {
        _ = launch(route: "home")
        let group = el("home.group.\(Fixture.group)")
        XCTAssertTrue(group.waitForExistence(timeout: 8), "no group on Home")
        group.press(forDuration: 1.0)
        let delete = app.buttons["Delete group"]
        XCTAssertTrue(delete.waitForExistence(timeout: 5), "the group's long press offers no Delete group")
        delete.tap()
        app.alerts.firstMatch.buttons["Delete group"].tap()
        XCTAssertTrue(el("home.group.\(Fixture.group)").waitForNonExistence(timeout: 5), "the group is still there")
        XCTAssertTrue(app.staticTexts[Fixture.groupedList].exists, "its list went with it")
    }

    /// F30: Inbox and Today are not offered for renaming or deleting.
    func testInboxCannotBeRenamedOrDeleted() {
        _ = launch(route: "home")
        let inbox = el("home.view.Inbox")
        XCTAssertTrue(inbox.waitForExistence(timeout: 8), "no Inbox on Home")
        inbox.press(forDuration: 1.0)
        XCTAssertTrue(app.buttons["Colour…"].waitForExistence(timeout: 5), "the Inbox menu did not open")
        XCTAssertFalse(app.buttons["Rename…"].exists, "Inbox offered Rename")
        XCTAssertFalse(app.buttons["Delete…"].exists, "Inbox offered Delete")
    }

    /// F43: the Search key puts the keyboard away.
    func testTheSearchKeyPutsTheKeyboardAway() {
        _ = launch(route: "search")
        let field = el("search.field")
        XCTAssertTrue(field.waitForExistence(timeout: 8), "no search field")
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "search did not open with the keyboard up")
        app.typeText("Plain\n")
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5), "the Search key left the keyboard up")
    }
}
