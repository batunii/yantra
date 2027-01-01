import XCTest
@testable import YantraCore

/// A `#word` typed in a task's row becomes a label exactly when Android's does.
///
/// `conformance/capture/label-draft.json` is `CaptureParse.kt`'s own answer (`tools/Oracle.kt`):
///
///     bash conformance/tools/oracle.sh labeldraft /tmp/draft.json 200000
///     YANTRA_DRAFTS=/tmp/draft.json swift test --filter LabelDraftTests
final class LabelDraftTests: XCTestCase {

    private struct Case: Decodable {
        var text: String; var caret: Int; var from: Int?; var typed: String?
        var after: String; var afterCaret: Int; var closed: String?
        var kept: String?; var keptCaret: Int?; var offered: [String]?
    }

    /// `DRAFT_LABELS` in `Oracle.kt`.
    private let labels = ["bug", "Bugfix", "home", "Home-office", "debug", "work", "Σας", "İpek", "ui_2", "x"]

    func testEveryDraftIsReadAsAndroidReadsIt() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_DRAFTS"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("capture/label-draft.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        var wrong: [String] = []
        for c in cases {
            let draft = CaptureParse.labelDraft(c.text, caret: c.caret)
            var ok = draft?.0.location == c.from && draft.map { Array($0.1.utf16) } == c.typed.map { Array($0.utf16) }
            // `labelClosedBy` is asked with the field's own caret, which is never outside the text.
            if c.caret >= 0, c.caret <= c.text.utf16.count {
                let closed = CaptureParse.labelClosedBy(before: c.text, beforeCaret: c.caret, after: c.after, afterCaret: c.afterCaret)
                ok = ok && closed.map { Array($0.1.utf16) } == c.closed.map { Array($0.utf16) }
            }
            if let draft {
                let kept = CaptureParse.withoutToken(c.text, draft.0)
                ok = ok && Array(kept.0.utf16) == c.kept.map { Array($0.utf16) } && kept.1 == c.keptCaret
                ok = ok && CaptureParse.labelSuggestions(draft.1, labels) == c.offered
            }
            if !ok { wrong.append("\(c.text.debugDescription) caret \(c.caret) after \(c.after.debugDescription)") }
        }
        XCTAssertGreaterThanOrEqual(cases.count, 1500)
        XCTAssertEqual(wrong.count, 0, "of \(cases.count); first:\n" + wrong.prefix(5).joined(separator: "\n"))
    }

    /// `LabelSuggestions.kt:54-101` under a row, `ListSuggestions.kt:92-94,182-185` in the capture bar.
    func testWhatEachStripOffers() {
        let row = CaptureParse.rowLabelStrip("Bug", labels)
        XCTAssertEqual(row.offered, ["bug", "Bugfix", "debug"])
        XCTAssertNil(row.new, "a name that exists is not offered as a new one")
        XCTAssertEqual(CaptureParse.rowLabelStrip("zz", labels).new, "zz")
        XCTAssertNil(CaptureParse.rowLabelStrip("", labels).new)
        XCTAssertEqual(CaptureParse.captureLabelMatches("bugf", labels), ["Bugfix"])
        XCTAssertEqual(CaptureParse.captureLabelMatches("work", labels), [], "nothing left to offer")
        let settled = CaptureParse.settle("a #bu", NSRange(location: 2, length: 3), "#bug")
        XCTAssertEqual(settled.0, "a #bug ")
        XCTAssertEqual(settled.1, 7)
    }

    /// `LabelRepository.all`: one name per tag, the speaking row's, ordered as `LabelDao.all` sorts.
    func testTheTagsOfferedAreOneNamePerTag() throws {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("names-\(UUID())")
        defer { try? FileManager.default.removeItem(at: root) }
        let registry = WorkspaceRegistry(root: root)
        let local = WorkspaceStore(root: registry.dir(for: ""), id: "")
        local.scaffold(name: "Personal", now: 1)
        local.writeLabels([LabelDef(id: ":label:zeta", name: "zeta"), LabelDef(id: ":label:beta", name: "beta", color: LabelPalette.defaultFor("beta"))])
        let team = WorkspaceStore(root: registry.dir(for: "w1"), id: "w1")
        team.scaffold(name: "Team", now: 2)
        team.writeLabels([LabelDef(id: "w1:label:beta", name: "Beta", color: nil), LabelDef(id: "w1:label:alpha", name: "Alpha")])
        XCTAssertEqual(WorkspaceIndex.read([local, team]).labelNames, ["Alpha", "Beta", "zeta"])
    }

    /// A field that cannot say where its caret is: the edit says it.
    func testTheCaretIsReadFromTheEdit() {
        func caret(_ before: String, _ after: String) -> Int { CaptureParse.caretAfter(before: before, after: after) }
        XCTAssertEqual(caret("", "#"), 1)
        XCTAssertEqual(caret("x #a", "x #aa"), 5, "a letter typed twice is read at the end")
        XCTAssertEqual(caret("x #tag", "x #tag "), 7)
        XCTAssertEqual(caret("x #tag y", "x #tag  y"), 7, "a space before a space closes the word")
        XCTAssertEqual(caret("a b", "ab"), 1, "deleting")
        XCTAssertEqual(caret("same", "same"), 4)
        // An emoji is two units, as the fields count them.
        XCTAssertEqual(caret("\u{1F600} #", "\u{1F600} #b"), 5)
        // And what it is for: a space that finishes a label, wherever it was typed.
        for (before, after) in [("x #tag", "x #tag "), ("#tag y", "#tag  y"), ("#tag", "#tag\n")] {
            let at = caret(before, after)
            XCTAssertEqual(CaptureParse.labelClosedBy(before: before, beforeCaret: at - 1, after: after, afterCaret: at)?.1, "tag", after)
        }
        XCTAssertNil(CaptureParse.labelClosedBy(before: "#tag", beforeCaret: caret("#tag", "#tags") - 1, after: "#tags",
                                                afterCaret: caret("#tag", "#tags")))
    }

    /// The view asks after every edit, with the caret read from it: an emptied line gives -1, a paste
    /// gives a caret past the end of what was there. Neither is a finished label, and neither traps.
    func testACaretOutsideTheTextOrMoreThanOneCharacterClosesNothing() {
        XCTAssertNil(CaptureParse.labelClosedBy(before: "#home", beforeCaret: -1, after: "", afterCaret: 0))
        XCTAssertNil(CaptureParse.labelClosedBy(before: "", beforeCaret: 11, after: "a pasted #x ", afterCaret: 12))
        XCTAssertNil(CaptureParse.labelClosedBy(before: "#ho", beforeCaret: 9, after: "#ho ", afterCaret: 10))
        XCTAssertNil(CaptureParse.labelClosedBy(before: "#ho", beforeCaret: 3, after: "#home ", afterCaret: 6))
        XCTAssertNil(CaptureParse.labelClosedBy(before: "", beforeCaret: -1, after: "", afterCaret: 0))
    }

    /// SwiftUI hands keystrokes that come close together over as one change; each is still asked.
    func testSeveralCharactersAtOnceCloseTheLabelsTheyFinish() {
        func closed(_ before: String, _ after: String, inBurst: Bool = true) -> [(name: String, near: Int)] {
            CaptureParse.labelsClosedByInsertion(before: before, after: after, inBurst: inBurst)
        }
        /// What is saved once the words go, as the page does it.
        func saved(_ after: String, _ found: [(name: String, near: Int)], caret: Int) -> (text: String, caret: Int) {
            ClosedLabelWords.without(found.map { .init(name: $0.name, near: $0.near) }, in: after, caret: caret)
        }
        let line = "Call the vet #pets !High\n"
        let r = closed("Call the vet", line)
        XCTAssertEqual(r.map(\.name), ["pets"])
        XCTAssertEqual(r.map(\.near), [13])
        XCTAssertEqual(saved(line, r, caret: line.utf16.count).text, "Call the vet !High\n")
        XCTAssertEqual(saved(line, r, caret: line.utf16.count).caret, "Call the vet !High\n".utf16.count)
        // Two labels, typed in the middle: the text after the caret is untouched.
        let m = closed("a  z", "a #b #c  z")
        XCTAssertEqual(m.map(\.name), ["b", "c"])
        XCTAssertEqual(m.map(\.near), [2, 5])
        XCTAssertEqual(saved("a #b #c  z", m, caret: 8).text, "a  z")
        XCTAssertEqual(saved("a #b #c  z", m, caret: 8).caret, 2)
        // A suggestion that completes the word and adds its space, typing or after a pause.
        for inBurst in [true, false] {
            let s = closed("x #pe", "x #pets ", inBurst: inBurst)
            XCTAssertEqual(s.map(\.name), ["pets"])
            XCTAssertEqual(saved("x #pets ", s, caret: 8).text, "x ")
        }
        // Nothing finished, one character, or not an insertion: none, and the one-key rule decides.
        XCTAssertTrue(closed("x", "x #pets").isEmpty)
        XCTAssertTrue(closed("#pets", "#pets ").isEmpty)
        XCTAssertTrue(closed("#pets abc", "#pets xyz w").isEmpty)
    }

    /// Pasted or dictated words keep their `#words`, as on Android (fable-ios-delta F4).
    func testPastedWordsAreNotTypedTags() {
        func closed(_ before: String, _ after: String) -> [String] {
            CaptureParse.labelsClosedByInsertion(before: before, after: after, inBurst: false).map(\.name)
        }
        XCTAssertEqual(closed("", "fix #123 and #124 before release"), [])
        XCTAssertEqual(closed("see ", "see #123 "), [])
        XCTAssertEqual(closed("x #pe", "x #pets and more"), [], "the space is not the last thing inserted")
        XCTAssertEqual(closed("x #pe", "x #pets #home "), [], "more than the word being written")
    }
}
