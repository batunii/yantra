import XCTest
@testable import YantraCore

/// Emphasis, `==highlight==` and `<u>underline</u>`, against Android's own `Markdown` and `Links`
/// (`conformance/tools/oracle.sh`; `data/format/Markdown.kt`). The fixed strings among the cases are
/// those of Android's `MarkdownTest`, `MarkdownPlainTest` and `HighlightAndUnderlineTest`.
final class InlineMarkdownTests: XCTestCase {

    struct Toggled: Decodable, Equatable { let text: String; let from, to: Int }
    struct InlineCase: Decodable {
        let text: String; let runs: [String]; let plain, withoutLinks: String; let start, end: Int
        let highlight, underline: Toggled?; let highlighted, underlined: Bool; let draftAt: Int?; let draft: String?
    }

    private static let names: [Markdown.Kind: String] = [.code: "CODE", .bold: "BOLD", .italic: "ITALIC",
        .boldItalic: "BOLD_ITALIC", .highlight: "HIGHLIGHT", .underline: "UNDERLINE"]

    private func cases() throws -> [InlineCase] {
        try JSONDecoder().decode([InlineCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent("pages/inline.json")))
    }
    private func units(_ s: String) -> [UInt16] { Array(s.utf16) }

    func testRunsAndPlainReadingsAreAndroids() throws {
        let cases = try cases()
        XCTAssertEqual(cases.count, 1534)
        var wrong: [String] = []
        for c in cases {
            let runs = Markdown.runs(c.text).map {
                "\(Self.names[$0.kind]!) \($0.outer.location) \(NSMaxRange($0.outer)) \($0.inner.location) \(NSMaxRange($0.inner))"
            }
            if runs != c.runs { wrong.append("\(c.text.debugDescription) runs \(runs) vs \(c.runs)") }
            if units(Markdown.plain(c.text)) != units(c.plain) { wrong.append("\(c.text.debugDescription) plain \(Markdown.plain(c.text).debugDescription) vs \(c.plain.debugDescription)") }
            if units(inlinePlain(c.text)) != units(c.withoutLinks) { wrong.append("\(c.text.debugDescription) title \(inlinePlain(c.text).debugDescription) vs \(c.withoutLinks.debugDescription)") }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(3))")
    }

    func testTogglingAMarkIsAndroids() throws {
        var wrong: [String] = []
        for c in try cases() {
            for (kind, want, on) in [(Markdown.Kind.highlight, c.highlight, c.highlighted), (.underline, c.underline, c.underlined)] {
                let got = Markdown.toggleMark(c.text, c.start, c.end, kind).map { Toggled(text: $0.text, from: $0.selection.location, to: NSMaxRange($0.selection)) }
                if got.map({ units($0.text) }) != want.map({ units($0.text) }) || got?.from != want?.from || got?.to != want?.to {
                    wrong.append("\(c.text.debugDescription) \(c.start)..\(c.end) \(kind): \(String(describing: got)) vs \(String(describing: want))")
                }
                if Markdown.isMarked(c.text, c.start, c.end, kind) != on { wrong.append("\(c.text.debugDescription) \(c.start)..\(c.end) \(kind) on") }
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(3))")
    }

    /// The `[[` being typed, found by UTF-16 offset: a character outside the BMP before it used to
    /// move the range.
    func testTheLinkBeingTypedIsFoundWhereItIs() throws {
        var wrong: [String] = []
        for c in try cases() {
            let got = Links.draft(c.text, caret: c.start)
            if got?.0.location != c.draftAt || got.map({ units($0.1) }) != c.draft.map({ units($0) }) {
                wrong.append("\(c.text.debugDescription) at \(c.start): \(String(describing: got)) vs \(String(describing: c.draftAt)) \(c.draft ?? "-")")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(3))")
        XCTAssertEqual(Links.draft("\u{1F600} [[mi", caret: 7)?.0, NSRange(location: 3, length: 4))
    }

    /// What a widget, a notification and the player say: no markers.
    func testATitleLosesItsMarks() {
        XCTAssertEqual(inlinePlain("==Ship== the <u>beta</u> [[now|^1]]"), "Ship the beta now")
    }
}
