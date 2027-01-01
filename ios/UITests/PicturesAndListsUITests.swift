import UIKit
import XCTest

/// A picture on a page opens, zooms and closes — `ui/components/PictureViewer.kt`.
///
/// The simulator puts both fingers of a pinch down at once, which a hand does not (CLAUDE.md, "Found
/// on a real phone"), so the pinch still has to be tried on a phone.
final class PictureViewerUITests: YantraUITestCase {

    private func words(_ said: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    private func openThePicture() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let picture = el("picture.open.fixture-image")
        XCTAssertTrue(picture.waitForExistence(timeout: 8), "the fixture's picture is not on its page")
        // It is under two drawings.
        for _ in 0..<6 where !picture.isHittable { app.swipeUp() }
        XCTAssertTrue(picture.isHittable, "the picture could not be scrolled into reach")
        picture.tap()
        XCTAssertTrue(el("picture.viewer").waitForExistence(timeout: 5), "tapping the picture opened nothing")
    }

    private func zoom() -> String { (el("picture.viewer").value as? String) ?? "" }

    private func waitForZoom(_ format: String, _ said: String, _ message: String) {
        let changed = expectation(for: NSPredicate(format: format, said), evaluatedWith: el("picture.viewer"))
        XCTAssertEqual(XCTWaiter.wait(for: [changed], timeout: 5), .completed, "\(message); it reads \(zoom())")
    }

    func testAPictureOpensZoomsAndCloses() {
        openThePicture()
        XCTAssertEqual(zoom(), "100 percent")
        el("picture.viewer").doubleTap()
        waitForZoom("value == %@", "250 percent", "a double tap did not zoom in")
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "picture-zoomed"; shot.lifetime = .keepAlways
        add(shot)
        el("picture.viewer").doubleTap()
        waitForZoom("value == %@", "100 percent", "a second double tap did not go back")

        el("picture.close").tap()
        XCTAssertTrue(el("picture.viewer").waitForNonExistence(timeout: 5), "the cross did not close the picture")
        XCTAssertTrue(el("picture.open.fixture-image").exists, "closing the picture left its page too")
    }

    func testAPinchZooms() {
        openThePicture()
        el("picture.viewer").pinch(withScale: 2, velocity: 2)
        waitForZoom("value != %@", "100 percent", "a pinch did not zoom")
        el("picture.close").tap()
        XCTAssertTrue(el("picture.viewer").waitForNonExistence(timeout: 5), "the cross did not close a zoomed picture")
    }

    /// A picture held is chosen, and Delete then takes the picture, and only that, off the page.
    func testALongPressDeletesThePicture() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let picture = el("picture.open.fixture-image")
        XCTAssertTrue(picture.waitForExistence(timeout: 8), "the fixture's picture is not on its page")
        for _ in 0..<6 where !picture.isHittable { app.swipeUp() }
        XCTAssertTrue(picture.isHittable, "the picture could not be scrolled into reach")
        picture.press(forDuration: 1.2)
        let delete = el("choose.Delete")
        XCTAssertTrue(delete.waitForExistence(timeout: 5), "a long press offered no Delete")
        XCTAssertFalse(el("picture.viewer").exists, "the long press opened the picture")
        delete.tap()
        let question = app.alerts["Delete 1 block?"]
        XCTAssertTrue(question.waitForExistence(timeout: 5), "nobody asked before deleting")
        question.buttons["Delete"].tap()
        XCTAssertTrue(picture.waitForNonExistence(timeout: 5), "the picture is still on the page")
        XCTAssertFalse(el("picture.viewer").exists, "the long press opened the picture as well")

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(words("Some notes on this task.").waitForExistence(timeout: 8), "a line of writing went with the picture")
        XCTAssertTrue(words(Fixture.subtask).exists, "the subtask went with the picture")
        // A picture is read after its page is drawn.
        XCTAssertFalse(picture.waitForExistence(timeout: 3), "the picture came back")
    }
}

/// "1. " and "- " typed on a line (`BlockMarkdown`, `ClosedLabelWords.markerTyped`).
final class ListMarkerUITests: YantraUITestCase {

    /// Opens a page and a new line of `kind` on it, from the type bar.
    private func newLine(_ kind: String) {
        launch(route: "open:\(Fixture.plainTaskId)")
        tapKey(kind)
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
    }

    private func line(_ words: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", words)).firstMatch
    }

    /// Whether the type bar says the open line is of this kind: it marks the kind the line *is*. Asked
    /// before Return, because a saved "1. milk" reads back as a numbered line whether or not the line
    /// became one while it was typed.
    private func assertTheOpenLineIs(_ kind: String, _ message: String) {
        let chosen = app.buttons.matching(NSPredicate(format: "label == %@ AND isSelected == true", kind)).firstMatch
        XCTAssertTrue(chosen.waitForExistence(timeout: 5), message)
    }

    /// Whether `marker` is drawn on the row with these words, and not on some other.
    private func marked(_ words: String, _ marker: String) -> Bool {
        let row = line(words).frame
        return app.staticTexts.matching(NSPredicate(format: "label == %@", marker)).allElementsBoundByIndex.contains {
            $0.frame.maxX <= row.minX + 1 && abs($0.frame.minY - row.minY) < 16
        }
    }

    /// Typed in one go at XCUITest's pace: the line becomes a list and nothing typed after the marker
    /// is lost, though the line changes kind under the keys.
    func testAMarkerStartsAListAndFastTypingAfterItLosesNothing() {
        newLine("Note")
        app.typeText("1. milk and a dozen eggs, free range\n")
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "list-after-typing"; shot.lifetime = .keepAlways
        add(shot)
        XCTAssertTrue(line("milk and a dozen eggs, free range").waitForExistence(timeout: 5), "a key was lost, or the marker stayed in the words")
        XCTAssertTrue(app.staticTexts["1."].exists, "the line is not a numbered one")
        XCTAssertTrue(marked("milk and a dozen eggs, free range", "1."), "the number is on another row")

        // Written down, and not only drawn.
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(line("milk and a dozen eggs, free range").waitForExistence(timeout: 8))
        XCTAssertTrue(app.staticTexts["1."].exists, "the numbered line was not saved as one")
        XCTAssertTrue(marked("milk and a dozen eggs, free range", "1."), "the number is on another row")
    }

    /// The line becomes a list while it is open, and not only once it is saved and read back.
    func testAMarkerChangesTheOpenLineAtOnce() {
        for (marker, kind, drawn) in [("1. ", "Numbered", "1."), ("- ", "Bullet", "•")] {
            newLine("Note")
            assertTheOpenLineIs("Note", "the new line is not a note to begin with")
            app.typeText(marker + "milk")
            assertTheOpenLineIs(kind, "typing \(marker)did not change the open line")
            app.typeText("\n")
            XCTAssertTrue(line("milk").waitForExistence(timeout: 5), "the line does not read milk")
            XCTAssertTrue(marked("milk", drawn), "the row does not draw \(drawn)")
        }
    }

    /// On an empty line that is a numbered one already, "1. " starts it and is not kept:
    /// it read "1. 1. gh".
    func testAMarkerOnAnEmptyLineOfItsOwnKindIsNotKept() {
        newLine("Numbered")
        app.typeText("1. gh\n")
        XCTAssertTrue(line("gh").waitForExistence(timeout: 5), "the line does not read gh")
        XCTAssertFalse(line("1. gh").exists, "the marker was kept as words")
        XCTAssertTrue(marked("gh", "1."), "the line is not a numbered one")
    }

    /// The field is left alone while the line is open, so a pause changes nothing in it.
    func testAPauseAfterTheMarkerLosesNothing() {
        newLine("Note")
        app.typeText("- ")
        for (pause, word) in [(0.5, "one "), (0.6, "two "), (0.7, "three ")] {
            Thread.sleep(forTimeInterval: pause)
            app.typeText(word)
        }
        assertTheOpenLineIs("Bullet", "typing - did not make the open line a bullet")
        app.typeText("end\n")
        XCTAssertTrue(line("one two three end").waitForExistence(timeout: 5), "a key typed after a pause was lost")
        XCTAssertTrue(app.staticTexts["•"].exists, "the line is not a bullet")
        XCTAssertTrue(marked("one two three end", "•"), "the dot is on another row")
    }
}

/// Return with words after the caret (`TaskPageView.split`).
final class SplitLineUITests: YantraUITestCase {

    private func words(_ said: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", said)).firstMatch
    }

    private func rows(_ letters: String) -> [XCUIElement] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", letters)).allElementsBoundByIndex
    }

    /// Opens a bullet reading "strawberries marmalade" with the caret between the two words.
    private func openWithTheCaretBetweenTheWords() {
        launch(route: "open:\(Fixture.plainTaskId)")
        let key = app.buttons.matching(NSPredicate(format: "label == %@", "Bullet")).firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 8), "no Bullet key on the page")
        key.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
        app.typeText("strawberries marmalade")
        let typed = NSPredicate(format: "value == %@", "strawberries marmalade")
        let view = app.textViews.matching(typed).firstMatch, one = app.textFields.matching(typed).firstMatch
        XCTAssertTrue(view.waitForExistence(timeout: 5) || one.exists, "the line does not hold what was typed")
        let field = view.exists ? view : one
        // A tap puts the caret at the nearest edge of a word. The gap is the nearest for a quarter of
        // the line either side of it, so the width of the words need only be about right.
        let gap = ("strawberries" as NSString).size(withAttributes: [.font: UIFont.systemFont(ofSize: 14.5)]).width
        field.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: gap, dy: 0)).tap()
        // Two taps close together are a double tap, and the keys after it replace a word.
        Thread.sleep(forTimeInterval: 1)
    }

    func testReturnInTheMiddleOfALineMakesTwo() {
        openWithTheCaretBetweenTheWords()
        app.typeText("\n")
        // The second half is open, with the caret in it.
        let open = NSPredicate(format: "value CONTAINS %@ AND NOT (value CONTAINS %@)", "marmalade", "strawberries")
        XCTAssertTrue(app.textViews.matching(open).firstMatch.waitForExistence(timeout: 5)
                        || app.textFields.matching(open).firstMatch.exists, "the words after the caret did not open on a line of their own")

        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(words("Some notes on this task.").waitForExistence(timeout: 8))
        let first = rows("strawberries"), second = rows("marmalade")
        XCTAssertEqual(first.count, 1, "the first half is not on one line")
        XCTAssertEqual(second.count, 1, "the second half is not on one line")
        XCTAssertFalse(first[0].label.contains("marmalade"), "the line was not split")
        XCTAssertLessThan(first[0].frame.minY, second[0].frame.minY, "the second half is not under the first")
        XCTAssertEqual(app.staticTexts.matching(NSPredicate(format: "label == %@", "•")).count, 2, "both halves are bullets")
    }

    /// With its spaces one at a time: the tap puts the caret on either side of the one between the words.
    private func squashed(_ text: String) -> String {
        text.split(separator: " ").joined(separator: " ")
    }

    /// Return leaves the caret where it was among the words: in front of those that moved down. Keys
    /// that come after the new line has opened, unlike in the next test.
    func testTheCaretIsInFrontOfTheWordsThatMovedDown() {
        openWithTheCaretBetweenTheWords()
        app.typeText("\n")
        let open = NSPredicate(format: "value CONTAINS %@ AND NOT (value CONTAINS %@)", "marmalade", "strawberries")
        let line = app.textViews.matching(open).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: 5), "the words after the caret did not open on a line of their own")
        app.typeText("sweet ")
        let value: String = el("page.line").value as? String ?? ""
        XCTAssertEqual(squashed(value), "sweet marmalade", "the caret was not at the start of the new line")
    }

    /// Return and more keys in one go: the line changes under them. They go in front of the words that
    /// moved down, in the order they were typed.
    func testKeysTypedStraightAfterTheReturnAreKept() {
        openWithTheCaretBetweenTheWords()
        app.typeText("\nand bread ")
        // Leaving the page saves the open line.
        el("nav.back").tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5), "Back left the page open")
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(words("Some notes on this task.").waitForExistence(timeout: 8))
        let all = app.buttons.allElementsBoundByIndex.map(\.label)
        func letters(_ text: String) -> String { String(text.filter(\.isLetter).sorted()) }
        XCTAssertTrue(all.contains { letters($0) == letters("strawberries") }, "the first half is not on a line of its own: \(all)")
        XCTAssertTrue(all.contains { letters($0) == letters("marmalade and bread") }, "keys typed after the Return were lost: \(all)")
        XCTAssertTrue(all.contains { squashed($0) == "and bread marmalade" }, "the keys are not at the start of the new line: \(all)")
    }
}

/// The type bar offers Paste for a picture just copied, and for nothing else (`CopiedPicture`; that it
/// stops after two minutes is tested there).
final class PastePictureUITests: YantraUITestCase {

    /// Left on the clipboard, the picture is offered to every test after these: each starts the app
    /// afresh, and a fresh app has not seen it before.
    override func tearDownWithError() throws {
        UIPasteboard.general.items = []
        try super.tearDownWithError()
    }

    private func copy(_ put: (UIPasteboard) -> Void) { put(UIPasteboard.general) }

    func testPasteIsOfferedForACopiedPictureOnly() {
        copy { $0.string = "only words" }
        launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertTrue(app.buttons["Note"].waitForExistence(timeout: 8), "no type bar on the page")
        XCTAssertFalse(el("page.pastePicture").exists, "Paste was offered for words")

        copy {
            $0.image = UIGraphicsImageRenderer(size: CGSize(width: 40, height: 40)).image { ctx in
                UIColor.orange.setFill(); ctx.fill(CGRect(x: 0, y: 0, width: 40, height: 40))
            }
        }
        launch(route: "open:\(Fixture.plainTaskId)")
        XCTAssertTrue(el("page.pastePicture").waitForExistence(timeout: 8), "a picture just copied is not offered")
    }

    /// Tapped, the picture goes under the open line, whose words are kept, and the typing goes on to a
    /// new line after it.
    func testPasteAddsThePictureAndTheTypingGoesOn() {
        copy {
            $0.image = UIGraphicsImageRenderer(size: CGSize(width: 40, height: 40)).image { ctx in
                UIColor.orange.setFill(); ctx.fill(CGRect(x: 0, y: 0, width: 40, height: 40))
            }
        }
        launch(route: "open:\(Fixture.plainTaskId)")
        let key = app.buttons.matching(NSPredicate(format: "label == %@", "Note")).firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 8), "no Note key on the page")
        let pictures = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", "picture.open."))
        let fixture = el("picture.open.fixture-image")
        XCTAssertTrue(fixture.waitForExistence(timeout: 8), "the fixture's picture is not on its page")
        key.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
        app.typeText("before it")
        let paste = el("page.pastePicture")
        XCTAssertTrue(paste.waitForExistence(timeout: 5), "a picture just copied is not offered")
        paste.tap()

        let pasted = pictures.matching(NSPredicate(format: "identifier != %@", "picture.open.fixture-image")).firstMatch
        XCTAssertTrue(pasted.waitForExistence(timeout: 10), "Paste was tapped and no picture came")
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the typing did not go on after the picture")
        app.typeText("after it\n")

        func line(_ words: String) -> XCUIElement {
            app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", words)).firstMatch
        }
        XCTAssertTrue(line("after it").waitForExistence(timeout: 5), "what was typed after the picture is not on the page")
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(line("before it").waitForExistence(timeout: 8), "the open line lost its words to the paste")
        XCTAssertTrue(pasted.waitForExistence(timeout: 8), "the picture was not saved")
        XCTAssertLessThan(line("before it").frame.minY, pasted.frame.minY, "the picture is not under the line")
        XCTAssertLessThan(pasted.frame.minY, line("after it").frame.minY, "the new line is not under the picture")
    }
}
