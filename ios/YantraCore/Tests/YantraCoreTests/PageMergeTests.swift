import XCTest
@testable import YantraCore

/// Page merges against what Android's own `ConflictResolver` makes of the same three files
/// (`conformance/tools/oracle.sh`).
final class PageMergeTests: XCTestCase {

    struct MergeCase: Decodable { let name: String?; let path: String?; let base, local, remote, merged: String }

    private func cases(_ name: String) throws -> [MergeCase] {
        try JSONDecoder().decode([MergeCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent(name)))
    }

    private func merge(_ c: MergeCase, swapped: Bool = false) -> Data? {
        ConflictResolver.resolve(path: "pages/p1.md", local: Data((swapped ? c.remote : c.local).utf8),
                                 remote: Data((swapped ? c.local : c.remote).utf8),
                                 device: swapped ? "phone-b" : "phone-a", otherDevice: swapped ? "phone-a" : "phone-b",
                                 base: Data(c.base.utf8)).bytes
    }

    /// The named cases: a reorder leads whatever the clocks say, an event is matched by its id, and
    /// both devices land on the same bytes.
    func testNamedPageMergesAreAndroids() throws {
        let pages = try cases("pages/merge.json").filter { ($0.path ?? "").hasSuffix(".md") }
        XCTAssertEqual(pages.count, 8)
        for c in pages {
            XCTAssertEqual(merge(c), Data(c.merged.utf8), c.name ?? "")
            XCTAssertEqual(merge(c, swapped: true), merge(c), "from the other side: \(c.name ?? "")")
        }
    }

    func testRandomPageMergesAreAndroids() throws {
        var wrong: [String] = []
        for (i, c) in try cases("pages/merge-random.json").enumerated() {
            let got = merge(c)
            if got != Data(c.merged.utf8) {
                wrong.append("\(i): base \(c.base.debugDescription)\n    local \(c.local.debugDescription)\n    remote \(c.remote.debugDescription)\n    want \(c.merged.debugDescription)\n    got  \(String(decoding: got ?? Data(), as: UTF8.self).debugDescription)")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) merges differ:\n" + wrong.prefix(3).joined(separator: "\n"))
    }
}
