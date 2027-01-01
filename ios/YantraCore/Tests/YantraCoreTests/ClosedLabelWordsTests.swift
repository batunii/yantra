import XCTest
@testable import YantraCore

/// A finished `#word` leaves a row's field from the text as it is then, never as it was.
final class ClosedLabelWordsTests: XCTestCase {

    /// Run 52642720402: `!High` and Return typed straight after `#pets ` must survive the word going.
    func testKeysTypedAfterTheWordWasFinishedAreKept() {
        var w = ClosedLabelWords()
        w.edited(from: "Call the vet tomorrow #pets", to: "Call the vet tomorrow #pets ", at: 0)
        w.closed("pets", near: 22)
        // The field moved on before the line was saved.
        w.edited(from: "Call the vet tomorrow #pets ", to: "Call the vet tomorrow #pets !High", at: 0.1)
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

    /// Keys typed after any pause are kept, and a word stays until the line is saved: nothing is
    /// taken out of the text in between (fable-ios-delta F3).
    func testTheWordWaitsForTheSaveHoweverLongThatTakes() {
        var w = ClosedLabelWords()
        w.closed("pets", near: 4)
        w.edited(from: "Vet #pets ", to: "Vet #pets !", at: 60)
        XCTAssertFalse(w.isEmpty)
        XCTAssertEqual(w.taken(from: "Vet #pets !", caret: 11).text, "Vet !")
        XCTAssertFalse(w.isEmpty, "a write with the line still open took the words with it")
        let s = w.take(from: "Vet #pets !", caret: 11)
        XCTAssertEqual(s.text, "Vet !")
        XCTAssertEqual(s.caret, 5)
        XCTAssertTrue(w.isEmpty)
        XCTAssertEqual(w.take(from: "Vet !", caret: 5).text, "Vet !", "nothing left to take")
    }

    /// The label's spelling is the registry's; the word that leaves is the one typed (F1).
    func testAWordLeavesInTheLettersItWasTypedIn() throws {
        let typed = "Vet #P\u{00C9}ts"
        let (span, name) = try XCTUnwrap(CaptureParse.labelClosedBy(before: typed, beforeCaret: 9, after: typed + " ", afterCaret: 10))
        var w = ClosedLabelWords()
        w.closed(name, near: span.location)
        XCTAssertEqual(w.take(from: typed + " now", caret: 13).text, "Vet now")
    }

    /// A finished word that is deleted is forgotten: the same letters typed later, and not finished,
    /// are the person's (F1).
    func testAWordDeletedFromTheFieldIsForgotten() {
        var w = ClosedLabelWords()
        w.closed("pets", near: 4)
        var text = "Vet #pets "
        while text != "Vet " { let next = String(text.dropLast()); w.edited(from: text, to: next, at: 0); text = next }
        XCTAssertTrue(w.isEmpty)
        for c in "#pets" { let next = text + String(c); w.edited(from: text, to: next, at: 0); text = next }
        XCTAssertEqual(w.take(from: text, caret: 9).text, "Vet #pets")
    }

    /// Each word moves with the text around it, so its own copy goes and not another.
    func testAWordIsFollowedThroughEdits() {
        var w = ClosedLabelWords()
        w.closed("a", near: 0)
        w.edited(from: "#a ", to: "#a x #a y", at: 0)
        w.edited(from: "#a x #a y", to: "so #a x #a y", at: 0)
        XCTAssertEqual(w.words.map(\.near), [3])
        XCTAssertEqual(w.take(from: "so #a x #a y", caret: 12).text, "so x #a y")
        // Its space deleted and typed again closes it twice: one word, one copy gone.
        var t = ClosedLabelWords()
        t.closed("a", near: 5); t.edited(from: "#a x #a ", to: "#a x #a", at: 0)
        t.edited(from: "#a x #a", to: "#a x #a ", at: 0); t.closed("a", near: 5)
        XCTAssertEqual(t.take(from: "#a x #a ", caret: 8).text, "#a x ")
    }

    // MARK: the marker

    /// Types `text` a key at a time into an empty line of `type`, as the page does. Returns what the
    /// line is and what is saved.
    private func line(_ text: String, type: String, batch: Int = 1) -> (type: String, text: String, field: String) {
        var w = ClosedLabelWords(), kind = type, field = ""
        var keys = Array(text)
        while !keys.isEmpty {
            let next = field + String(keys.prefix(batch))
            keys.removeFirst(min(batch, keys.count))
            w.edited(from: field, to: next, at: 0)
            if let b = w.markerTyped(from: field, to: next, currentType: kind) { kind = b.type }
            field = next
        }
        return (kind, w.take(from: field, caret: 0).text, field)
    }

    /// "1. " starts a list and every key typed after it is kept, however the keys are batched.
    func testAMarkerStartsTheListAndNoKeyAfterItIsLost() {
        for batch in 1...12 {
            for from in [NodeType.paragraph, NodeType.numbered, NodeType.bullet] {
                let l = line("1. milk and eggs", type: from, batch: batch)
                XCTAssertEqual(l.type, NodeType.numbered, "from \(from), \(batch) at a time")
                XCTAssertEqual(l.text, "milk and eggs", "from \(from), \(batch) at a time")
                XCTAssertEqual(l.field, "1. milk and eggs", "the field was rewritten under the keys")
            }
        }
        XCTAssertEqual(line("- - x", type: NodeType.paragraph).text, "x", "as Android: the second is typed on an empty bullet")
        XCTAssertEqual(line("1. - x", type: NodeType.paragraph).type, NodeType.bullet)
        XCTAssertEqual(line("1. - x", type: NodeType.paragraph).text, "x")
        // With words on the line a marker of its own kind is only writing.
        XCTAssertEqual(line("a 1. b", type: NodeType.numbered).text, "a 1. b")
    }

    func testAMarkerBrokenOrTypedBeforeStaysInTheText() {
        var w = ClosedLabelWords()
        XCTAssertEqual(w.markerTyped(from: "1.", to: "1. ", currentType: NodeType.numbered)?.rest, "")
        XCTAssertEqual(w.marker, "1. ")
        // Backspace into it: what is left is text. Its space again, and it is a marker again.
        w.edited(from: "1. ", to: "1.", at: 0)
        XCTAssertEqual(w.take(from: "1.", caret: 2).text, "1.")
        w.edited(from: "1.", to: "1. ", at: 0)
        XCTAssertNotNil(w.markerTyped(from: "1.", to: "1. ", currentType: NodeType.numbered))
        w.edited(from: "1. ", to: "x1. ", at: 0)
        XCTAssertEqual(w.marker, "")
        // In front of words already there: the words stay, the caret keeps its place among them.
        var b = ClosedLabelWords()
        XCTAssertEqual(b.markerTyped(from: "-milk", to: "- milk", currentType: NodeType.paragraph), .init(type: NodeType.bullet, rest: "milk"))
        let s = b.take(from: "- milk", caret: 2)
        XCTAssertEqual(s.text, "milk"); XCTAssertEqual(s.caret, 0)
    }

    /// What Return saves, and what goes on to the next line, with everything waiting taken out.
    func testReturnTakesWhatWaitsOutOfBothSides() {
        func returned(_ text: String, _ set: (inout ClosedLabelWords) -> Void) -> [String?] {
            var w = ClosedLabelWords(); set(&w)
            let r = w.returned(text, at: text.utf16.firstIndex(of: 0x0A)!.utf16Offset(in: text))
            XCTAssertTrue(w.isEmpty)
            return [r.before, r.after]
        }
        XCTAssertEqual(returned("Vet #pets\n") { $0.closed("pets", near: 4) }, ["Vet", nil])
        XCTAssertEqual(returned("#pets\nB") { $0.closed("pets", near: 0) }, ["", "B"])
        XCTAssertEqual(returned("a #b c\nd #b e") { $0.closed("b", near: 9) }, ["a #b c", "d e"])
        XCTAssertEqual(returned("1. milk\nB") { _ = $0.markerTyped(from: "1.", to: "1. ", currentType: NodeType.paragraph) }, ["milk", "B"])
        XCTAssertEqual(returned("one \n") { _ in }, ["one ", nil])
    }

    /// The row draws no marker of its own beside one still in the field.
    func testTheFieldsMarkerStandsInForTheRows() {
        var w = ClosedLabelWords()
        XCTAssertFalse(w.showsMarker(of: NodeType.numbered))
        _ = w.markerTyped(from: "", to: "1. ", currentType: NodeType.paragraph)
        XCTAssertTrue(w.showsMarker(of: NodeType.numbered))
        XCTAssertFalse(w.showsMarker(of: NodeType.bullet), "made a bullet from the type bar since")
        _ = w.markerTyped(from: "1. -", to: "1. - ", currentType: NodeType.numbered)
        XCTAssertTrue(w.showsMarker(of: NodeType.bullet))
    }

    /// Both waiting at once: a task made by "[] " with a tag straight after it.
    func testAMarkerAndAWordLeaveTogether() {
        var w = ClosedLabelWords()
        XCTAssertEqual(w.markerTyped(from: "[]", to: "[] ", currentType: NodeType.paragraph)?.type, NodeType.task)
        w.closed("pets", near: 3)
        XCTAssertEqual(w.take(from: "[] #pets call", caret: 13).text, "call")
    }

    /// A tag in front of a dash leaves the dash as words; it must not make the task a bullet (F2).
    func testATagInFrontOfADashDoesNotMakeABullet() {
        var w = ClosedLabelWords()
        w.closed("home", near: 0)
        let text = "#home - call plumber"
        let saved = w.take(from: text, caret: 20).text
        XCTAssertEqual(saved, "- call plumber")
        XCTAssertNil(w.markerTyped(from: text, to: saved, currentType: NodeType.task))
    }

    /// Keys that arrive while the app is busy are one run of typing; a paste after a pause is not.
    func testAChangeStraightAfterAnotherIsABurst() {
        var w = ClosedLabelWords()
        w.edited(from: "", to: "a", at: 10)
        XCTAssertFalse(w.inBurst, "nothing came before it")
        w.handled(at: 12)   // two seconds writing: not a pause
        w.edited(from: "a", to: "a #b c", at: 12.1)
        XCTAssertTrue(w.inBurst)
        w.handled(at: 12.2)
        w.edited(from: "a #b c", to: "a #b c #d e", at: 14)
        XCTAssertFalse(w.inBurst)
        w.reset()
        w.edited(from: "", to: "x", at: 14.1)
        XCTAssertFalse(w.inBurst, "another line's typing")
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

    func testResetForgetsEverythingWaiting() {
        var w = ClosedLabelWords()
        w.closed("x", near: 0)
        XCTAssertNotNil(w.markerTyped(from: "-", to: "- ", currentType: NodeType.paragraph))
        w.reset()
        XCTAssertTrue(w.isEmpty)
        XCTAssertEqual(w.take(from: "- #x ", caret: 5).text, "- #x ")
    }
}
