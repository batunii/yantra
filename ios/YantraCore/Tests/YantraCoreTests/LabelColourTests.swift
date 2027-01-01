import XCTest
@testable import YantraCore

/// Recolouring a label, and what "no colour" means — `LabelRepository.getOrCreate`/`setColor`.
extension WorkspaceTests {

    private func def(_ name: String) -> LabelDef? { store.readLabels().first { $0.name == name } }

    func testANewLabelIsWrittenWithTheColourItsNameSeeds() throws {
        try writer.upsertLabel("errands")
        // Not nil: on Android a stored nil is the neutral chip somebody chose, so a label made here
        // with no colour came out grey on every other device.
        XCTAssertEqual(def("errands")?.color, LabelPalette.defaultFor("errands"))
    }

    func testRecolouringChangesTheOneEntryAndKeepsItsIdentity() throws {
        try writer.upsertLabel("errands")
        let id = def("errands")?.id
        try writer.setLabelColor("Errands", LabelPalette.swatches[1].light)
        XCTAssertEqual(store.readLabels().filter { $0.name.lowercased() == "errands" }.count, 1)
        XCTAssertEqual(def("errands")?.id, id)
        XCTAssertEqual(def("errands")?.color, LabelPalette.swatches[1].light)
        XCTAssertEqual(LabelPalette.stored("errands", registry: index.labels), LabelPalette.swatches[1].light)
    }

    func testNoColourIsAChoiceAndSurvivesAReadBack() throws {
        try writer.upsertLabel("errands")
        try writer.setLabelColor("errands", nil)
        XCTAssertNil(def("errands")?.color)
        // Neutral, not the seed: the seed is only for a label the registry has never heard of.
        XCTAssertNil(LabelPalette.stored("errands", registry: index.labels))
        XCTAssertEqual(LabelPalette.stored("never-registered", registry: index.labels),
                       LabelPalette.defaultFor("never-registered"))
        // And a later upsert with no colour does not quietly re-seed it.
        try writer.upsertLabel("errands")
        XCTAssertNil(def("errands")?.color)
    }

    func testRecolouringALabelTheRegistryHasNotSeenAddsIt() throws {
        try writer.setLabelColor("fresh", LabelPalette.swatches[3].light)
        XCTAssertEqual(def("fresh")?.color, LabelPalette.swatches[3].light)
    }

    /// Two labels made from one line: the second counts the first, though the index has neither yet.
    func testLabelsMadeTogetherTakeDifferentColours() throws {
        let before = index
        for name in ["alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel", "india"] { try writer.upsertLabel(name, known: before) }
        XCTAssertEqual(Set(store.readLabels().map(\.color)).count, 9)
    }

    /// A tag another workspace has keeps that workspace's colour: the entry made here is the seed, which
    /// a colour somebody chose speaks over. A fresh one would have looked chosen, and could have won.
    func testATagKnownElsewhereIsWrittenWithItsSeed() throws {
        let other = WorkspaceStore(root: store.root.appendingPathComponent("../other-\(UUID())"), id: "other")
        defer { try? FileManager.default.removeItem(at: other.root) }
        let there = WorkspaceWriter(store: other, device: "t")
        try there.upsertLabel("bug", color: LabelPalette.byName("Navy")!.light)
        for name in ["one", "two", "three", "four", "five", "six"] { try there.upsertLabel(name) }
        try writer.upsertLabel("bug", known: WorkspaceIndex.read([store, other]))
        XCTAssertEqual(def("bug")?.color, LabelPalette.defaultFor("bug"))
        // And a new one counts what every workspace wears.
        let all = WorkspaceIndex.read([store, other])
        try writer.upsertLabel("seven", known: all)
        XCTAssertFalse(other.readLabels().contains { $0.color == def("seven")?.color })
    }
}
