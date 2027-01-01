import XCTest
@testable import YantraCore

/// The open line's field while letters are being composed (Japanese, Chinese, an accent): what the page
/// is told, in what order, and what is in its hands when it saves. The field here is a stand-in, which
/// reports the end of a composition at once, a turn later or not at all: which of them UIKit does is
/// not written down, so each has to be right.
@MainActor
private final class Field: LineSurface {
    enum Report: CaseIterable { case atOnce, later, never }
    let report: Report
    var words = "", caretAt = 0, isComposing = false
    private var before = ""
    var onChange: () -> Void = {}
    init(_ report: Report) { self.report = report }

    func endComposing() {
        guard isComposing else { return }
        isComposing = false
        if report == .atOnce { onChange() }
    }
    func put(_ text: String, caret: Int) { words = text; caretAt = caret; length = 0 }
    private var length = 0
    var selection: NSRange { NSRange(location: caretAt, length: length) }
    /// UIKit tells of a selection as it does of a change, in the middle of being asked for it.
    func select(_ range: NSRange) { caretAt = range.location; length = range.length; onChange() }

    func type(_ s: String) { insert(s); onChange() }
    /// Letters under composition, in place of those there were.
    func compose(_ s: String) {
        if !isComposing { before = words; isComposing = true } else { caretAt -= words.utf16.count - before.utf16.count; words = before }
        insert(s); onChange()
    }
    /// Backspaced away: the field says what it said, and nothing is marked.
    func cancel() { caretAt -= words.utf16.count - before.utf16.count; words = before; isComposing = false; onChange() }
    private func insert(_ s: String) {
        var u = Array(words.utf16)
        u.insert(contentsOf: Array(s.utf16), at: caretAt)
        words = String(decoding: u, as: UTF16.self); caretAt += s.utf16.count
    }
}

/// The page's side of it: the draft, and the words waiting to leave, as `TaskPageView` holds them.
@MainActor
private final class Page {
    let line = OpenLine(), field: Field
    var draft = "", caret = 0, closed = ClosedLabelWords(), now = 0.0
    var told: [String] = []
    init(_ report: Field.Report, _ text: String, caret at: Int? = nil) {
        field = Field(report)
        line.surface = field
        field.onChange = { [unowned self] in self.take(self.line.changed()) }
        open(text, caret: at)
    }
    func open(_ text: String, caret at: Int? = nil) {
        closed.reset(holding: text)
        draft = text; caret = at ?? text.utf16.count
        line.show(text, caret: caret)
    }
    func take(_ news: OpenLine.News, pasted: Bool = false) {
        now += 5
        switch news {
        case .nothing: break
        case let .composing(text, at): draft = text; caret = at
        case let .typed(from, to, at):
            told.append(to)
            draft = to; caret = at
            closed.edited(from: from, to: to, at: now, pasted: pasted)
            closed.handled(at: now)
        }
    }
    /// What a save of the line would write.
    func save() -> String { take(line.settle()); return closed.taken(from: draft, caret: caret).text }
}

final class OpenLineTests: XCTestCase {

    private func each(_ body: @MainActor (Field.Report) throws -> Void) rethrows {
        for report in Field.Report.allCases { try MainActor.assumeIsolated { try body(report) } }
    }

    /// Line A is being composed on when line B is tapped: A keeps what was typed, and B its own words.
    func testAWordBeingComposedStaysOnItsLine() {
        each { how in
            let p = Page(how, "abc")
            p.field.compose("に"); p.field.compose("にほ")
            XCTAssertEqual(p.save(), "abcにほ", "\(how)")
            p.open("line B")
            if how == .later { p.field.onChange() }
            XCTAssertEqual(p.field.words, "line B", "\(how)")
            XCTAssertEqual(p.save(), "line B", "\(how)")
            p.field.type("!")
            XCTAssertEqual(p.save(), "line B!", "\(how)")
        }
    }

    /// Even when nobody saved first, the field's old words are never told as typed on the new line.
    func testShowingALineOverACompositionTellsNothing() {
        each { how in
            let p = Page(how, "abc")
            p.field.compose("にほ")
            p.open("line B")
            if how == .later { p.field.onChange() }
            XCTAssertEqual(p.told, [], "\(how)")
            XCTAssertEqual(p.draft, "line B", "\(how)")
            XCTAssertEqual(p.line.seen, "line B", "\(how)")
        }
    }

    /// Backspaced away, the letters are gone from what is saved too.
    func testACancelledCompositionLeavesNothing() {
        each { how in
            let p = Page(how, "abc")
            p.field.compose("か")
            XCTAssertEqual(p.draft, "abcか")
            p.field.cancel()
            XCTAssertEqual(p.draft, "abc", "\(how)")
            XCTAssertEqual(p.save(), "abc", "\(how)")
        }
    }

    /// Composed in front of a finished tag and of pasted words, and saved before it was confirmed.
    func testWhatWaitsMovesWithAComposition() {
        each { how in
            let p = Page(how, "")
            p.field.type("#pets "); p.closed.closed("pets", near: 0)
            p.field.put("#pets cat friday", caret: 16)
            p.take(p.line.changed(), pasted: true)
            p.field.caretAt = 6
            p.field.compose("にほんご ")
            XCTAssertEqual(p.save(), "にほんご cat friday", "\(how)")
            XCTAssertEqual(p.caret, 11, "\(how)")
            let typed = p.closed.typedPart(of: p.draft, caret: p.caret)
            XCTAssertFalse(typed.contains("friday"), "\(how): a pasted day is read: \(typed)")
            XCTAssertTrue(typed.hasPrefix("にほんご "), "\(how): typed words are hidden: \(typed)")
        }
    }

    /// The field is off the screen before the page saves: what was composed is not lost, nor told twice.
    func testAFieldThatHasGoneLeavesItsLastWords() {
        MainActor.assumeIsolated {
            let p = Page(.never, "abc")
            p.field.compose("にほ")
            p.line.surface = nil
            XCTAssertEqual(p.save(), "abcにほ")
            XCTAssertEqual(p.line.seen, "abcにほ")
            XCTAssertEqual(p.save(), "abcにほ")
            XCTAssertEqual(p.told, ["abcにほ"])
        }
    }

    /// With nothing being composed, settling says nothing and changes nothing.
    func testSettlingAPlainLineIsNothing() {
        each { how in
            let p = Page(how, "abc")
            p.field.type("d")
            XCTAssertEqual(p.line.settle(), .nothing)
            XCTAssertEqual(p.told, ["abcd"])
        }
    }

    /// A mark put round the words selected, by its key: the words stay selected for a second one, and the
    /// change is the page's own and not typing.
    @MainActor func testWordsStaySelectedWhenTheyAreMarked() {
        let page = Page(.atOnce, "buy the milk")
        page.field.select(NSRange(location: 4, length: 3))
        guard let sel = page.line.selection, let marked = Markdown.toggleMark(page.draft, sel.location, NSMaxRange(sel), .highlight) else {
            return XCTFail("nothing is selected")
        }
        page.told = []
        page.line.show(marked.text, selecting: marked.selection)
        XCTAssertEqual(page.field.words, "buy ==the== milk")
        XCTAssertEqual(page.line.selection, NSRange(location: 6, length: 3))
        XCTAssertEqual(page.line.seen, "buy ==the== milk")
        XCTAssertEqual(page.told, [], "the page was told of its own change as typing")
    }
}
