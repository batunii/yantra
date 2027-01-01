import XCTest
@testable import YantraCore

/// How a line is drawn: markers only at the caret (`MarkersOnlyAtTheCaretTest`,
/// `HighlightAndUnderlineTest`), and the text left exactly as it is.
final class InlineLookTests: XCTestCase {

    private func look(_ text: String, _ caret: Int? = nil, to end: Int? = nil, emphasis: Bool = true,
                      open: (String) -> Bool = { _ in true }) -> InlineLook {
        let range = caret.map { NSRange(location: $0, length: (end ?? $0) - $0) }
        return InlineLook(text, emphasis: emphasis, caret: range, isOpen: open)
    }

    /// What is left to see.
    private func shown(_ text: String, _ l: InlineLook) -> String {
        let gone = IndexSet(l.hidden.flatMap { Array($0.location..<NSMaxRange($0)) })
        return String(decoding: text.utf16.enumerated().filter { !gone.contains($0.offset) }.map(\.element), as: UTF16.self)
    }

    private func words(_ style: InlineLook.Style, _ text: String, _ l: InlineLook) -> [String] {
        l.spans.filter { $0.style == style }.map { (text as NSString).substring(with: $0.range) }
    }

    func testWithNoCaretEveryMarkerIsHiddenAndTheLookStays() {
        let text = "make **this** *plain* `x` ==now== <u>here</u>"
        let l = look(text)
        XCTAssertEqual(shown(text, l), "make this plain x now here")
        XCTAssertEqual(words(.bold, text, l), ["this"])
        XCTAssertEqual(words(.italic, text, l), ["plain"])
        XCTAssertEqual(words(.code, text, l), ["x"])
        XCTAssertEqual(words(.highlight, text, l), ["now"])
        XCTAssertEqual(words(.underline, text, l), ["here"])
    }

    func testOnlyTheRunTheCaretTouchesShowsItsMarkers() {
        let text = "a **b** c *d*"
        for at in [2, 4, 5, 7] { XCTAssertEqual(shown(text, look(text, at)), "a **b** c d", "caret \(at)") }
        XCTAssertEqual(shown(text, look(text, 8)), "a b c d")
        XCTAssertEqual(shown(text, look(text, 13)), "a b c *d*")
        XCTAssertEqual(words(.marker, text, look(text, 4)).prefix(2), ["**", "**"], "a marker that shows is dim")
    }

    func testASelectionShowsEveryRunItOverlaps() {
        let text = "**a** **b** c"
        XCTAssertEqual(shown(text, look(text, 3, to: 8)), text)
    }

    func testOnlyTheOuterPairOfEmphasisInEmphasisGoes() {
        let text = "**a *b* c**"
        XCTAssertEqual(shown(text, look(text)), "a *b* c")
        XCTAssertEqual(words(.italic, text, look(text)), ["b"])
    }

    func testMarksInsideEmphasisAndRoundIt() {
        for text in ["**==x==**", "==**x**=="] {
            let l = look(text)
            XCTAssertEqual(shown(text, l), "x", text)
            XCTAssertFalse(words(.highlight, text, l).isEmpty)
            XCTAssertFalse(words(.bold, text, l).isEmpty)
        }
    }

    /// A task's title is a name, and names carry no marks. Its links are still links.
    func testATitleHasLinksAndNothingElse() {
        let text = "**buy** ==milk== [[Bob|^9f1e]]"
        let l = look(text, emphasis: false)
        XCTAssertEqual(shown(text, l), "**buy** ==milk== Bob")
        XCTAssertEqual(l.spans.map(\.style), [.link])
    }

    func testALinkIsAlwaysItsName() {
        let text = "see [[Call Bob|^9f1e]] **now**"
        for caret in [nil, 0, 4, 22] as [Int?] {
            let l = look(text, caret)
            XCTAssertTrue(shown(text, l).hasPrefix("see Call Bob "), "\(String(describing: caret))")
            XCTAssertEqual(words(.link, text, l), ["Call Bob"])
            XCTAssertEqual(l.links.map(\.targetId), ["9f1e"])
        }
        XCTAssertEqual(words(.brokenLink, text, look(text, open: { _ in false })), ["Call Bob"])
    }

    /// The marker is looked for in what is read, where a link is only its name.
    func testEmphasisRoundALink() {
        let text = "**see [[Bob|^9f1e]] now**"
        let l = look(text)
        XCTAssertEqual(shown(text, l), "see Bob now")
        XCTAssertEqual(words(.bold, text, l), ["see [[Bob|^9f1e]] now"])
    }

    /// Wherever the caret is, outside a link, nothing beside it is hidden but a link's own brackets.
    func testACaretIsNeverBesideAHiddenMarker() {
        for text in ["a **b** c", "x ==y== <u>z</u> w", "`code` and *it*", "**a *b* c** d", "👩‍👩‍👧 **é** e\u{301}"] {
            for at in 0...text.utf16.count {
                let hidden = look(text, at).hidden
                XCTAssertFalse(hidden.contains { $0.location <= at && at <= NSMaxRange($0) }, "\(text) at \(at)")
            }
        }
    }

    func testEveryRangeIsInTheText() {
        for text in ["", "*", "**", "==", "a **b** c", "[[a|^b]]", "==x== [[Call Bob|^9f1e]] **==z==**", "*a **b** c*", "👍 ==👍=="] {
            let n = text.utf16.count
            for at in 0...n {
                let l = look(text, at)
                for r in l.hidden + l.spans.map(\.range) + l.links.map(\.range) {
                    XCTAssertTrue(r.location >= 0 && r.length > 0 && NSMaxRange(r) <= n, "\(text) at \(at): \(r)")
                }
                for (a, b) in zip(l.hidden, l.hidden.dropFirst()) { XCTAssertLessThan(NSMaxRange(a), b.location + 1) }
            }
        }
    }

    func testEachLetterWithAllItIs() {
        let text = "a **b ==c== *d* e**"
        XCTAssertEqual(look(text).stretches.map { [(text as NSString).substring(with: $0.range): $0.styles] }, [
            ["**": [.hidden]], ["b ": [.bold]], ["==": [.hidden]], ["c": [.bold, .highlight]], ["==": [.hidden]], [" ": [.bold]],
            ["*": [.bold, .marker]], ["d": [.bold, .italic]], ["*": [.bold, .marker]], [" e": [.bold]], ["**": [.hidden]],
        ])
        XCTAssertEqual(look("plain").stretches, [])
        XCTAssertEqual(look("").stretches, [])
    }

    // MARK: the caret and a link

    private let linked = "see [[Bob|^9f1e]] now"      // the link is 4..<17

    func testACaretGoesOverALinkInOneStep() {
        func step(_ to: Int, from: Int) -> Int {
            Links.beside(NSRange(location: to, length: 0), was: NSRange(location: from, length: 0), in: linked).location
        }
        XCTAssertEqual(step(5, from: 4), 17, "going right")
        XCTAssertEqual(step(16, from: 17), 4, "going left")
        XCTAssertEqual(step(4, from: 3), 4)
        XCTAssertEqual(step(17, from: 18), 17)
        XCTAssertEqual(step(3, from: 4), 3)
        // However far it came: a tap that UIKit put in the middle of the name.
        XCTAssertEqual(step(6, from: 20), 4)
        XCTAssertEqual(step(6, from: 0), 17)
    }

    /// Half a link selected and deleted would leave the other half in the file.
    func testASelectionTakesALinkWhole() {
        func chosen(_ a: Int, _ b: Int) -> NSRange {
            Links.beside(NSRange(location: a, length: b - a), was: NSRange(location: a, length: 0), in: linked)
        }
        XCTAssertEqual(chosen(0, 8), NSRange(location: 0, length: 17))
        XCTAssertEqual(chosen(6, 20), NSRange(location: 4, length: 16))
        XCTAssertEqual(chosen(6, 9), NSRange(location: 4, length: 13))
        XCTAssertEqual(chosen(0, 4), NSRange(location: 0, length: 4))
        XCTAssertEqual(chosen(17, 21), NSRange(location: 17, length: 4))
    }

    func testTheLinkABackspaceWouldTake() {
        XCTAssertEqual(Links.ending(at: 17, in: linked), NSRange(location: 4, length: 13))
        XCTAssertNil(Links.ending(at: 16, in: linked))
        XCTAssertNil(Links.ending(at: 18, in: linked))
    }

    // MARK: a line nobody is writing on

    private func pieces(_ text: String, emphasis: Bool = true) -> [InlineLook.Piece] {
        InlineLook.pieces(text, emphasis: emphasis) { ["9f1e": "Robert ==Smith=="][$0] }
    }

    func testAClosedLineInPieces() {
        XCTAssertEqual(pieces("a **b** ==c=="), [
            .init("a ", []), .init("b", [.bold]), .init(" ", []), .init("c", [.highlight]),
        ])
        XCTAssertEqual(pieces("**==x==** `y`").map(\.text).joined(), "x y")
        XCTAssertEqual(pieces("**==x==**"), [.init("x", [.bold, .highlight])])
        XCTAssertEqual(pieces(""), [])
        XCTAssertEqual(pieces("**b**", emphasis: false), [.init("**b**", [])])
    }

    /// By the name its task has now, without the marks a name may be written with.
    func testALinkIsReadByItsTasksNameNow() {
        XCTAssertEqual(pieces("**see [[Bob|^9f1e]]**"), [
            .init("see ", [.bold]), .init("Robert Smith", [.bold, .link], link: "9f1e"),
        ])
        XCTAssertEqual(pieces("[[Gone|^ffff]]"), [.init("Gone", [.brokenLink], link: "ffff")])
    }

    /// The same words every other surface reads.
    func testTheWordsAreThoseOfThePlainReading() {
        for text in ["a **b** c", "**a *b* c** d", "==x== <u>y</u> **==z==**", "see [[Call Bob|^1234]] **now**", "*", "`a*b*`", "a == b == c"] {
            XCTAssertEqual(pieces(text).map(\.text).joined(), inlinePlain(text), text)
        }
    }
}
