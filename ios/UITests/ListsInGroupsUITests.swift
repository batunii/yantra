import XCTest

/// A list filed in a group is still a list (fable-ios-screens F15). `~Kitchen` names the fixture's
/// list inside "Projects", which capture used not to see: it made a second, top-level "Kitchen"
/// and filed the task there.
final class ListsInGroupsUITests: YantraUITestCase {

    func testTildeNamesAListInsideAGroup() {
        launch(route: "open:\(Fixture.listId)")
        let capture = captureField
        XCTAssertTrue(capture.waitForExistence(timeout: 8), "no capture bar on the list")
        capture.tap()
        capture.typeText("Buy stamps ~\(Fixture.groupedList)\n")

        // Not in the list it was typed in.
        XCTAssertFalse(el("task.row.Buy stamps").waitForExistence(timeout: 3), "the task stayed in \(Fixture.list)")

        // In the grouped list itself (before, a new top-level list of that name got it).
        launch(route: "open:fixture-grouped", reset: false)
        assertExists(el("task.row.Buy stamps"), "the task did not reach \(Fixture.groupedList) inside \(Fixture.group)")
    }
}
