import XCTest
@testable import YantraCore

/// Search finds what Android's finds, in its order, and marks the same letters.
///
/// `conformance/search/random.json` is Android's own answer (`tools/Search.kt`): `SearchCorpus`,
/// `SearchEngine` and `SearchArchive` over random rows, tags, archive files and queries. A bigger
/// run:
///
///     bash conformance/tools/oracle.sh search /tmp/search.json 3000
///     YANTRA_SEARCH=/tmp/search.json swift test --filter SearchTests
final class SearchTests: XCTestCase {

    private struct Row: Decodable { var id: String; var ws: String; var parent: String?; var type: String; var title: String?; var done: Bool?; var rank: String; var updatedAt: Int64 }
    private struct Tag: Decodable { var node: String; var name: String }
    private struct Snip: Decodable, Equatable { var text: String; var marks: [[Int]]; var line: String? }
    private struct Found: Decodable, Equatable {
        var id: String; var ws: String; var kind: String; var state: String; var title: String; var marks: [[Int]]
        var snippet: Snip?; var list: String?; var parent: String?; var updatedAt: Int64; var `where`: [String]
    }
    private struct Ask: Decodable { var query: String; var limit: Int; var total: Int; var hits: [Found] }
    private struct World: Decodable { var nodes: [Row]; var tags: [Tag]; var archives: [String: [String: String]]; var names: [String: String]; var asks: [Ask] }

    func testEveryQueryFindsWhatAndroidFinds() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_SEARCH"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("search/random.json")
        let worlds = try JSONDecoder().decode([World].self, from: Data(contentsOf: file))
        var asked = 0, wrong: [String] = []
        for (w, world) in worlds.enumerated() {
            var archived: [ArchivedEntry] = []
            for ws in ["", "w1"] {
                guard let files = world.archives[ws] else { continue }
                let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("search-\(UUID())")
                defer { try? FileManager.default.removeItem(at: root) }
                try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
                for (path, text) in files {
                    let f = root.appendingPathComponent(path)
                    try FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
                    try Data(text.utf8).write(to: f)
                }
                archived += SearchArchive.read(WorkspaceStore(root: root, id: ws))
            }
            let corpus = SearchCorpus.build(
                world.nodes.map { SearchNode(id: $0.id, workspaceId: $0.ws, parentId: $0.parent, type: $0.type, title: $0.title,
                                             done: $0.done ?? false, rank: $0.rank, updatedAt: $0.updatedAt) },
                tags: world.tags.map { SearchTag(nodeId: $0.node, name: $0.name) }, archived: archived)
            for (a, ask) in world.asks.enumerated() {
                let results = SearchEngine.search(corpus, ask.query, limit: ask.limit)
                let got = results.hits.map { h -> Found in
                    func pairs(_ r: [Range<Int>]) -> [[Int]] { r.map { [$0.lowerBound, $0.upperBound] } }
                    return Found(id: h.id, ws: h.workspaceId, kind: h.kind.rawValue, state: "\(h.state)".uppercased(), title: h.title,
                                 marks: pairs(h.titleMarks), snippet: h.snippet.map { Snip(text: $0.text, marks: pairs($0.marks), line: $0.lineId) },
                                 list: h.listTitle, parent: h.parentTitle, updatedAt: h.updatedAt, where: h.place(world.names))
                }
                asked += 1
                if results.total != ask.total || got != ask.hits {
                    let i = zip(got, ask.hits).enumerated().first { $0.element.0 != $0.element.1 }?.offset
                    wrong.append("world \(w) ask \(a) \(ask.query.debugDescription): \(results.total) of \(ask.total)\n  got  \(i.map { "\(got[$0])" } ?? "\(got.map(\.id))")\n  want \(i.map { "\(ask.hits[$0])" } ?? "\(ask.hits.map(\.id))")")
                }
            }
        }
        XCTAssertGreaterThanOrEqual(asked, 1800)
        XCTAssertEqual(wrong.count, 0, "of \(asked) queries; first:\n" + wrong.prefix(3).joined(separator: "\n"))
    }

    /// `SearchDao.kt:71-90`: the rows search reads are the index's own — pages and words, not
    /// pictures or sketches — and a tag is its workspace's spelling.
    func testTheCorpusReadsTheIndexAsAndroidReadsItsTables() throws {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("corpus-\(UUID())")
        defer { try? FileManager.default.removeItem(at: root) }
        let store = WorkspaceStore(root: root, id: "")
        store.scaffold(name: "Personal", now: 1)
        store.writeLabels([LabelDef(id: ":label:home", name: "Home")])
        func page(_ id: String, _ title: String, _ type: String, _ stamp: String, _ body: String) throws {
            try Data("---\nid: \(id)\ntype: \(type)\ntitle: \(title)\nmodified_at: \(stamp)\n---\n\n\(body)\n".utf8)
                .write(to: store.root.appendingPathComponent("pages/\(id).md"))
        }
        try page("l", "Chores", "list", "2026-12-01T00:00:00Z", "- [ ] Water plants ^t1 #home\n\nthe ferns too")
        try page("m", "Water board", "list", "2026-11-01T00:00:00Z", "![[image:yantra]]")
        let ix = WorkspaceIndex.read(store)
        let corpus = SearchCorpus.build(ix)
        XCTAssertEqual(SearchEngine.search(corpus, "water").hits.map(\.id), ["t1", "m"], "both titles begin with it, so the later change leads")
        let byTag = try XCTUnwrap(SearchEngine.search(corpus, "home").hits.first)
        XCTAssertEqual(byTag.snippet?.text, "#Home")
        XCTAssertEqual(SearchEngine.search(corpus, "ferns").hits.map(\.id), ["l"])
        XCTAssertEqual(SearchEngine.search(corpus, "yantra").total, 0, "a picture holds no words")
        XCTAssertEqual(ix.nodes["m"]?.updatedAt, ix.nodes["m"]?.createdAt)
    }

    /// `RecentSearches.remember`: newest first, one entry whatever its capitals, six kept.
    func testRecentSearchesKeepSixAndOneOfEach() {
        var recent: [String] = []
        for q in ["a", "Budget", "c", "d", "e", "f", "budget ", "g", "  "] { recent = RecentSearches.remember(recent, q) }
        XCTAssertEqual(recent, ["g", "budget", "f", "e", "d", "c"])
    }

    func testMarksCutTheTextIntoWeights() {
        func said(_ text: String, _ marks: [Range<Int>]) -> [String] {
            SearchText.pieces(text, marks).map { $0.marked ? "[\($0.text)]" : $0.text }
        }
        XCTAssertEqual(said("Pay the rent", [8..<12, 0..<3]), ["[Pay]", " the ", "[rent]"])
        XCTAssertEqual(said("rent", []), ["rent"])
        XCTAssertEqual(said("\u{1F600} ab", [3..<4]), ["\u{1F600} ", "[a]", "b"])
        // A mark past the end, or over another, draws no character twice.
        XCTAssertEqual(said("abcd", [1..<3, 2..<9]), ["a", "[bc]", "[d]"])
        XCTAssertFalse(SearchText.asks(" -- "))
        XCTAssertTrue(SearchText.asks("rent"))
    }
}
