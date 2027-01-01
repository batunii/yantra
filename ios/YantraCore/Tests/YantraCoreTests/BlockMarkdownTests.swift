import XCTest
@testable import YantraCore

/// The marker typed at the start of a line, against Android's own `BlockMarkdown`
/// (`conformance/tools/oracle.sh`; `ui/node/BlockMarkdown.kt`).
final class BlockMarkdownTests: XCTestCase {

    struct MarkerCase: Decodable { let text, type: String; let become, rest: String? }

    func testEveryMarkerIsReadAsAndroidReadsIt() throws {
        let cases = try JSONDecoder().decode([MarkerCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent("pages/markers.json")))
        XCTAssertEqual(cases.count, 720)
        XCTAssertGreaterThan(cases.filter { $0.become != nil }.count, 100)
        var wrong: [String] = []
        for c in cases {
            let got = BlockMarkdown.match(c.text, currentType: c.type)
            if got?.type != c.become || got.map({ Array($0.rest.utf16) }) != c.rest.map({ Array($0.utf16) }) {
                wrong.append("\(c.text.debugDescription) in \(c.type): \(String(describing: got)) vs \(c.become ?? "nil") \(c.rest ?? "")")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(4))")
    }

    /// Only when text was added, so deleting back through a marker cannot fire it again
    /// (`BlockEditing.onValueChange`, ui/node/NodePageScreen.kt:2770).
    func testOnlyTypingFires() {
        XCTAssertEqual(BlockMarkdown.typed(old: "-", new: "- ", currentType: NodeType.paragraph), .init(type: NodeType.bullet, rest: ""))
        XCTAssertNil(BlockMarkdown.typed(old: "- a", new: "- ", currentType: NodeType.paragraph))
        XCTAssertNil(BlockMarkdown.typed(old: "- ", new: "- ", currentType: NodeType.paragraph))
        // Counted in UTF-16 units, as Kotlin's `length` is.
        XCTAssertNotNil(BlockMarkdown.typed(old: "- ", new: "- \u{301}", currentType: NodeType.paragraph))
    }

    /// The marker goes and the line changes kind in one write.
    func testBecomingWritesTheKindAndTheRest() throws {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("marker-\(UUID())")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = WorkspaceStore(root: dir, id: ""); store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "d")
        let page = try writer.createTopLevel(type: NodeType.list, title: "L")
        _ = try writer.addBlock(to: page, type: NodeType.paragraph, text: "-")
        let b = try XCTUnwrap(BlockMarkdown.typed(old: "-", new: "- milk", currentType: NodeType.paragraph))
        _ = try writer.convertBlock(pageId: page, index: 0, to: b.type, text: b.rest)
        XCTAssertEqual(store.readPage(page)?.blocks.map { PageCodec.encodeBlock($0) }, ["- milk"])
    }

    /// `the marker typed on an empty line of its own kind starts the list` (BlockMarkdownTest.kt).
    func testTheMarkerTypedOnAnEmptyLineOfItsOwnKindStartsTheList() {
        func again(_ old: String, _ new: String, _ type: String) -> String? {
            BlockMarkdown.startsEmptyAgain(old: old, new: new, currentType: type)
        }
        XCTAssertEqual(again("", "1. ", NodeType.numbered), "")
        XCTAssertEqual(again("", "1. gh", NodeType.numbered), "gh")
        XCTAssertEqual(again("", "- ", NodeType.bullet), "")
        // With words on the line it is still writing: "1. " after text is not at the start anyway,
        // and a marker typed into a line that had words before stays.
        XCTAssertNil(again("x", "1. x", NodeType.numbered))
        // Another kind's marker is match's business, not this.
        XCTAssertNil(again("", "- ", NodeType.numbered))
        XCTAssertNil(again("", "1.", NodeType.numbered))
        // Typed a key at a time: the space arrives on a line already holding "1.".
        XCTAssertEqual(again("1.", "1. ", NodeType.numbered), "")
        XCTAssertEqual(again("-", "- ", NodeType.bullet), "")
    }

    /// `Enter is found where the keyboard put it` (BlockMarkdownTest.kt).
    func testEnterIsFoundWhereTheKeyboardPutIt() {
        func enter(_ old: String, _ new: String) -> Int? { BlockMarkdown.enterAt(old: old, new: new) }
        // A plain Enter at the end, and in the middle.
        XCTAssertEqual(enter("gh", "gh\n"), 2)
        XCTAssertEqual(enter("gh", "g\nh"), 1)
        // Enter in one edit with a correction to the word before it: the first change is the
        // corrected letter, the break comes after it.
        XCTAssertEqual(enter("1. gg", "1. Gg\n"), 5)
        XCTAssertEqual(enter("1.", "1. \n"), 3)
        // No new break: not Enter, even if the text already holds one.
        XCTAssertNil(enter("a\nb", "a\nbc"))
        XCTAssertNil(enter("gh", "ghi"))
        // A break added to text that already had one is still found.
        XCTAssertEqual(enter("a\nb", "a\nb\n"), 3)
    }

    /// Return batched with the keys around it is still Return (fable-ios-delta F5), and a paste of
    /// several lines is not.
    func testReturnIsFoundInABatchOfKeys() {
        func parts(_ old: String, _ new: String) -> [String]? {
            BlockMarkdown.returnTyped(old: old, new: new).map { [$0.before, $0.after] }
        }
        XCTAssertEqual(parts("Buy", "Buy milk\nB"), ["Buy milk", "B"])
        XCTAssertEqual(parts("Buy milk", "Buy milk\n"), ["Buy milk", ""])
        XCTAssertEqual(parts("Buy mlk", "Buy milk \n"), ["Buy milk ", ""])
        XCTAssertEqual(parts("one two", "one \ntwo"), ["one ", "two"])
        XCTAssertEqual(parts("\u{1F600}x", "\u{1F600}\nx"), ["\u{1F600}", "x"])
        // Already holding pasted breaks: the next Return is still one.
        XCTAssertEqual(parts("a\nb", "a\nb\n"), ["a\nb", ""])
        XCTAssertNil(parts("", "a\nb\nc"), "several lines pasted")
        XCTAssertNil(parts("", "a\r\nb"))
        XCTAssertNil(parts("a", "ab"))
        XCTAssertEqual(BlockMarkdown.kindAfterReturn(NodeType.heading), NodeType.paragraph)
        XCTAssertEqual(BlockMarkdown.kindAfterReturn(NodeType.numbered), NodeType.numbered)
    }

    /// Two Returns in one run of keys are two Returns: "eggs", typed while the first was being saved,
    /// was glued to "milk" on one line (fable-ios-port F10). A paste is still a paste.
    func testSeveralReturnsInARunOfKeysAreTakenOneAtATime() {
        func parts(_ old: String, _ new: String, _ inBurst: Bool) -> [String]? {
            BlockMarkdown.returnTyped(old: old, new: new, inBurst: inBurst).map { [$0.before, $0.after] }
        }
        XCTAssertEqual(parts("mil", "milk\neggs and bread\n", true), ["milk", "eggs and bread\n"])
        XCTAssertEqual(parts("", "eggs and bread\n", true), ["eggs and bread", ""])
        XCTAssertNil(parts("mil", "milk\neggs and bread\n", false))
        XCTAssertNil(parts("", "a\nb\nc\nd\ne", true), "nobody presses Return four times while one key is handled")
        var w = ClosedLabelWords()
        let r = w.returned("milk\n\n", at: 4, typed: 1)
        XCTAssertEqual([r.before, r.after], ["milk", nil], "a break was left in a line being saved")
    }
}
