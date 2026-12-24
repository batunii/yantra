import XCTest
@testable import YantraCore

/// One tag per name, against what Android's `LabelCanon` and `LabelRegistry` make of the same text
/// (`conformance/tools/oracle.sh`).
final class LabelRulesTests: XCTestCase {

    struct Word: Decodable { let typed: String; let word: String; let key: String }
    struct Registry: Decodable { let workspace: String; let file: String; let merged: String; let unchanged: Bool }
    struct Random: Decodable { let words: [Word]; let registries: [Registry] }

    private var roots: [URL] = []
    override func tearDown() { roots.forEach { try? FileManager.default.removeItem(at: $0) }; roots = [] }

    private func load<T: Decodable>(_ type: T.Type, _ name: String) throws -> T {
        try JSONDecoder().decode(type, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent(name)))
    }

    private func workspace(_ id: String = "") throws -> (WorkspaceStore, WorkspaceWriter, String) {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("yantra-label-\(UUID().uuidString)")
        roots.append(root)
        let store = WorkspaceStore(root: root, id: id); store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "test")
        return (store, writer, try writer.createTopLevel(type: NodeType.list, title: "L"))
    }

    private func labelsFile(_ store: WorkspaceStore) -> String {
        String(decoding: (try? Data(contentsOf: store.root.appendingPathComponent(".yantra/meta/labels.json"))) ?? Data(), as: UTF8.self)
    }

    private func defs(_ json: String) throws -> [LabelDef] { try JSONDecoder().decode([LabelDef].self, from: Data(json.utf8)) }

    func testTypedNamesBecomeAndroidsWords() throws {
        let cases = try load([Word].self, "labels/words.json") + load(Random.self, "labels/registry.json").words
        var wrong: [String] = []
        for c in cases {
            let word = LabelCanon.wordFor(c.typed), key = LabelCanon.key(c.typed)
            if Array(word.utf16) != Array(c.word.utf16) || Array(key.utf16) != Array(c.key.utf16) {
                wrong.append("\(c.typed.debugDescription): word \(word.debugDescription) want \(c.word.debugDescription), key \(key.debugDescription) want \(c.key.debugDescription)")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) differ:\n" + wrong.prefix(8).joined(separator: "\n"))
    }

    func testDuplicatesMergeAsAndroidMergesThem() throws {
        var wrong: [String] = []
        for c in try load(Random.self, "labels/registry.json").registries {
            let had = try defs(c.file)
            let merged = LabelRegistry.merged(workspaceId: c.workspace, had)
            let written = FilterJSON.encode(merged ?? had)
            if Data(written.utf8) != Data(c.merged.utf8) || (merged == nil) != c.unchanged {
                wrong.append("\(c.workspace): \(c.file)\n    want \(c.merged) unchanged \(c.unchanged)\n    got  \(written) unchanged \(merged == nil)")
            }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) registries differ:\n" + wrong.prefix(5).joined(separator: "\n"))
    }

    /// `Workspaces.open` → `WorkspaceStore.mergeDuplicateLabels`.
    func testOpeningAWorkspaceMergesDuplicates() throws {
        let (store, _, _) = try workspace("w1")
        let chosen: Int64 = 1
        store.writeLabels([LabelDef(id: ":label:questions", name: "questions", color: LabelPalette.defaultFor("questions")),
                           LabelDef(id: "w1:label:sync", name: "sync", color: nil),
                           LabelDef(id: "w1:label:questions", name: "Questions", color: chosen)])
        store.upkeep()
        XCTAssertEqual(store.readLabels(), [LabelDef(id: "w1:label:questions", name: "questions", color: chosen),
                                            LabelDef(id: "w1:label:sync", name: "sync", color: nil)])
        let once = labelsFile(store)
        store.upkeep()
        XCTAssertEqual(labelsFile(store), once)
    }

    /// `WorkspaceWriter.upsertLabel` (Kotlin lines 1006-1030): in place, under this workspace's id,
    /// spelled as first written.
    func testARecolourKeepsPositionAndSpelling() throws {
        let (store, writer, _) = try workspace("w1")
        store.writeLabels([LabelDef(id: "w1:label:bug", name: "Bug", color: 1), LabelDef(id: "w1:label:sync", name: "sync", color: 2)])
        try writer.setLabelColor("bug", 3)
        XCTAssertEqual(store.readLabels(), [LabelDef(id: "w1:label:bug", name: "Bug", color: 3), LabelDef(id: "w1:label:sync", name: "sync", color: 2)])
        try writer.upsertLabel(LabelDef(id: "other:label:sync", name: "SYNC", color: nil))
        XCTAssertEqual(store.readLabels(), [LabelDef(id: "w1:label:bug", name: "Bug", color: 3), LabelDef(id: "w1:label:sync", name: "sync", color: nil)])
    }

    /// `LabelRepository.getOrCreate` (`Repos.kt:852`): the one door a tag is made through.
    func testANewLabelIsOneWord() throws {
        let (store, writer, _) = try workspace()
        XCTAssertEqual(try writer.upsertLabel("  #work [trips] "), "work-trips")
        XCTAssertNil(try writer.upsertLabel("#["))
        XCTAssertEqual(try writer.upsertLabel("Work-Trips"), "work-trips")
        XCTAssertEqual(store.readLabels().map(\.name), ["work-trips"])
    }

    /// `applyCaptured` and `attach` (`Repos.kt:521-522, 869-875`): a typed tag goes on the line in the
    /// spelling the tag already has, once.
    func testATypedTagAttachesInTheSpellingItHas() throws {
        let (local, writer, list) = try workspace()
        let (shared, _, sharedList) = try workspace("w1")
        try writer.upsertLabel("bug")
        let task = try writer.addBlock(to: list, type: NodeType.task, text: "T", labels: ["onLine"])
        _ = sharedList
        shared.writeLabels([LabelDef(id: "w1:label:sync", name: "Sync", color: 1)])
        let index = WorkspaceIndex.read([local, shared])

        XCTAssertEqual(index.attaching(["#Bug", "SYNC", "ONLINE", "new one", "New One", "#["], to: []),
                       ["bug", "Sync", "onLine", "new-one"])
        XCTAssertEqual(index.attaching(["Bug"], to: ["bug", "x"]), ["bug", "x"])

        try writer.attachLabel(task, "#Bug", known: index)
        try writer.attachLabel(task, "bug", known: index)
        XCTAssertEqual(local.readPage(list)?.blocks.first.flatMap { if case let .task(t) = $0 { return t.labels }; return nil }, ["onLine", "bug"])
        XCTAssertEqual(local.readLabels().map(\.name), ["bug"])
    }
}
