import UIKit
import XCTest

/// A picture on a page opens, zooms and closes — `ui/components/PictureViewer.kt`.
///
/// The simulator puts both fingers of a pinch down at once, which a hand does not (CLAUDE.md, "Found
/// on a real phone"), so the pinch still has to be tried on a phone.
final class PictureViewerUITests: YantraUITestCase {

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
}

/// "1. " and "- " typed on a line (`BlockMarkdown`, `ClosedLabelWords.markerTyped`).
final class ListMarkerUITests: YantraUITestCase {

    /// Opens a page and a new line of `kind` on it, from the type bar.
    private func newLine(_ kind: String) {
        launch(route: "open:\(Fixture.plainTaskId)")
        let key = app.buttons.matching(NSPredicate(format: "label == %@", kind)).firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: 8), "no \(kind) key on the page")
        key.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the new line did not take the keyboard")
    }

    private func line(_ words: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", words)).firstMatch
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

        // Written down, and not only drawn.
        launch(route: "open:\(Fixture.plainTaskId)", reset: false)
        XCTAssertTrue(line("milk and a dozen eggs, free range").waitForExistence(timeout: 8))
        XCTAssertTrue(app.staticTexts["1."].exists, "the numbered line was not saved as one")
    }

    /// On an empty line that is a numbered one already, "1. " starts it and is not kept:
    /// it read "1. 1. gh".
    func testAMarkerOnAnEmptyLineOfItsOwnKindIsNotKept() {
        newLine("Numbered")
        app.typeText("1. gh\n")
        XCTAssertTrue(line("gh").waitForExistence(timeout: 5), "the line does not read gh")
        XCTAssertFalse(line("1. gh").exists, "the marker was kept as words")
    }

    /// The field is left alone while the line is open, so a pause changes nothing in it.
    func testAPauseAfterTheMarkerLosesNothing() {
        newLine("Note")
        app.typeText("- ")
        for (pause, word) in [(0.5, "one "), (0.6, "two "), (0.7, "three ")] {
            Thread.sleep(forTimeInterval: pause)
            app.typeText(word)
        }
        app.typeText("end\n")
        XCTAssertTrue(line("one two three end").waitForExistence(timeout: 5), "a key typed after a pause was lost")
        XCTAssertTrue(app.staticTexts["•"].exists, "the line is not a bullet")
    }
}

/// The type bar offers Paste for a picture just copied, and for nothing else (`CopiedPicture`; that it
/// stops after two minutes is tested there).
final class PastePictureUITests: YantraUITestCase {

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
}
