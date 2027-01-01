import XCTest

/// Reaching what is on a page the way a person does: by scrolling to it.
///
/// A line under the type bar, or a key past its right edge, exists for XCUITest and has a frame. A tap
/// at that frame lands on whatever is drawn there: run 53179996558 tapped the Bullet key where it
/// meant to open a task, and a line was added in place of a page opening.
extension YantraUITestCase {

    /// The type bar's key for a kind of line, scrolled to if it is off the side. What is in front of it
    /// depends on the moment: Paste comes first while a copied picture is offered.
    func tapKey(_ kind: String, file: StaticString = #filePath, line: UInt = #line) {
        let key = app.buttons.matching(NSPredicate(format: "label == %@", kind)).firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 8), "no \(kind) key on the page", file: file, line: line)
        let bar = app.scrollViews.containing(NSPredicate(format: "label == %@", kind)).firstMatch
        // Along the keys: the bar's frame goes on down behind them, under a keyboard that is up.
        let right = bar.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0)).withOffset(CGVector(dx: 0, dy: 27))
        let left = bar.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0)).withOffset(CGVector(dx: 0, dy: 27))
        for _ in 0..<4 where !key.isHittable { right.press(forDuration: 0.05, thenDragTo: left) }
        XCTAssertTrue(key.isHittable, "the \(kind) key cannot be scrolled to", file: file, line: line)
        key.tap()
    }

    /// Opens the page of the task line that says `words`, by its arrow, and sees that it is that page.
    func openPage(ofLine words: String, file: StaticString = #filePath, line: UInt = #line) {
        let row = app.buttons.matching(NSPredicate(format: "label == %@", words)).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 8), "no line says \(words)", file: file, line: line)
        // The first arrow after the words, counted and not measured: the page may still be scrolling.
        let labels: [String] = app.buttons.allElementsBoundByIndex.map(\.label)
        guard let at = labels.firstIndex(of: words) else { return XCTFail("no line says \(words)", file: file, line: line) }
        let before = labels[..<at].filter { $0 == "Open task" }.count
        let arrow = app.buttons.matching(NSPredicate(format: "label == %@", "Open task")).element(boundBy: before)
        let page = app.scrollViews.containing(NSPredicate(format: "label == %@", words)).firstMatch
        for _ in 0..<6 where !arrow.isHittable { page.swipeUp(velocity: .slow) }
        XCTAssertTrue(arrow.isHittable, "the arrow of \(words) cannot be scrolled to", file: file, line: line)
        arrow.tap()
        let title = app.textFields.matching(NSPredicate(format: "value == %@", words)).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: 8), "the page of \(words) did not open", file: file, line: line)
    }
}
