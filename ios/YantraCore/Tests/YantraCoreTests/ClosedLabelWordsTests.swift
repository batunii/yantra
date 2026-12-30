import XCTest
@testable import YantraCore

/// A finished `#word` leaves a row's field from the text as it is then, never as it was.
final class ClosedLabelWordsTests: XCTestCase {

    /// Run 52642720402: `!High` and Return typed straight after `#pets ` must survive the word going.
    func testKeysTypedAfterTheWordWasFinishedAreKept() {
        var w = ClosedLabelWords()
        w.edited(); w.closed("pets", near: 22)
        // The field moved on before the line was saved.
        let s = w.take(from: "Call the vet tomorrow #pets !High", caret: 33)
        XCTAssertEqual(s.text, "Call the vet tomorrow !High")
        XCTAssertEqual(s.caret, 27)
        XCTAssertTrue(w.isEmpty)
    }

    func testTwoFinishedWordsBothGoAndTheRestStays() {
        var w = ClosedLabelWords()
        w.closed("pets", near: 13); w.closed("home", near: 19)
        XCTAssertEqual(w.take(from: "Feed the cat #pets #home !High", caret: 30).text, "Feed the cat !High")
        // Typed as one change, both were finished at its end: the nearest copy is still its own.
        var b = ClosedLabelWords()
        b.closed("pets", near: 25); b.closed("home", near: 25)
        XCTAssertEqual(b.take(from: "Feed the cat #pets #home !High", caret: 30).text, "Feed the cat !High")
    }

    /// The quiet-moment removal is dropped when a key came after it was asked for, and the words wait.
    func testASettleAskedBeforeANewerKeyIsDropped() {
        var w = ClosedLabelWords()
        w.edited(); w.closed("pets", near: 4)
        let mark = w.edits
        w.edited()   // "!" arrived
        XCTAssertNil(w.settle("Vet #pets !", caret: 11, ifStill: mark))
        XCTAssertFalse(w.isEmpty, "a stale request took the words with it")
        let now = w.edits
        let s = w.settle("Vet #pets !", caret: 11, ifStill: now)
        XCTAssertEqual(s?.text, "Vet !")
        XCTAssertEqual(s?.caret, 5)
        XCTAssertTrue(w.isEmpty)
        XCTAssertNil(w.settle("Vet !", caret: 5, ifStill: now), "nothing left to take")
    }

    func testOnlyAWordStandingAloneIsTakenAndTheNearestCopy() {
        // Changed or deleted since: left alone.
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "pets", near: 0)], in: "#petsy x", caret: 8).text, "#petsy x")
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "pets", near: 0)], in: "x", caret: 1).text, "x")
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "pets", near: 0)], in: "a#pets b", caret: 0).text, "a#pets b")
        // An older copy earlier in the line stays; the one finished is the one that goes.
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "a", near: 7)], in: "#a x y #a z", caret: 0).text, "#a x y z")
        // The same name finished twice takes two copies.
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "a", near: 0), .init(name: "a", near: 3)], in: "#a #a q", caret: 7).text, "q")
        // At the end, after Return took its newline off; and with the caret before the word.
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "pets", near: 4)], in: "Vet #pets", caret: 9).text, "Vet")
        let early = ClosedLabelWords.without([.init(name: "pets", near: 4)], in: "Vet #pets x", caret: 2)
        XCTAssertEqual(early.text, "Vet x"); XCTAssertEqual(early.caret, 2)
        // A caret inside the word lands where it was.
        XCTAssertEqual(ClosedLabelWords.without([.init(name: "pets", near: 4)], in: "Vet #pets x", caret: 6).caret, 3)
    }

    /// Reset forgets the words, never the count: a request from the old line cannot match the new one.
    func testResetKeepsTheCount() {
        var w = ClosedLabelWords()
        w.edited(); w.closed("x", near: 0)
        let mark = w.edits
        w.reset()
        XCTAssertEqual(w.edits, mark)
        XCTAssertTrue(w.isEmpty)
        XCTAssertNil(w.settle("#x ", caret: 3, ifStill: mark))
    }
}
