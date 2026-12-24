import XCTest
@testable import YantraCore

/// The line under a task's title is Android's, part for part.
///
/// `conformance/meta/rowmeta.json` is Android's own answer (`tools/Rows.kt`): random tasks, each read
/// in a random view through its `Salience.grammar`, `RowContext.metaContext` and `rowMetaParts`.
/// A bigger run:
///
///     bash conformance/tools/oracle.sh rowmeta /tmp/rowmeta.json 100000
///     YANTRA_ROWMETA=/tmp/rowmeta.json swift test --filter RowMetaTests
final class RowMetaTests: XCTestCase {

    private struct Tag: Decodable { var id: String; var name: String; var colour: Int64? }
    private struct Part: Decodable, Equatable { var text: String; var role: String; var kind: String?; var tone: String?; var colour: Int64?; var dot: Int64? }
    private struct Case: Decodable {
        var list: String?; var listColour: Int64?; var workspaceColour: Int64?; var workspaceId: String
        var due: String?; var dueTime: String?; var deadline: String?; var assignee: String?; var tags: [Tag]
        var done: Bool; var doneOn: String?; var filter: String?; var singleWorkspace: Bool; var me: String?
        var timing: Bool; var today: String; var now: String; var week: Bool; var listedUnder: String?
        var history: Bool; var parts: [Part]; var text: String
    }

    private static var conformance: URL {
        var u = URL(fileURLWithPath: #filePath)
        for _ in 0..<5 { u.deleteLastPathComponent() }
        return u.appendingPathComponent("conformance")
    }

    private func seconds(_ time: String?) -> Int? {
        time.map { $0.split(separator: ":").compactMap { Int($0) } }.map { $0[0] * 3600 + $0[1] * 60 }
    }

    func testEveryRowSaysWhatAndroidSays() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_ROWMETA"].map(URL.init(fileURLWithPath:))
            ?? Self.conformance.appendingPathComponent("meta/rowmeta.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        let posix = Locale(identifier: "en_US_POSIX")
        var wrong: [String] = []
        for (i, c) in cases.enumerated() {
            let task = RowMetaTask(
                list: c.list, listColour: c.listColour, workspaceColour: c.workspaceColour, workspaceId: c.workspaceId,
                due: c.due.flatMap { LocalDate($0) }, dueTime: seconds(c.dueTime), deadline: c.deadline.flatMap { LocalDate($0) },
                assignee: c.assignee, tags: c.tags.map { MetaTag(id: $0.id, name: $0.name, colour: $0.colour) },
                done: c.done, doneOn: c.doneOn.flatMap { LocalDate($0) })
            let today = try XCTUnwrap(LocalDate(c.today))
            let now = try XCTUnwrap(seconds(c.now))
            var context: RowMetaContext
            if c.history {
                context = RowMetaContext(today: today, history: true)
            } else if c.week {
                context = RowMetaContext(today: today, now: now, listedUnder: c.listedUnder.flatMap { LocalDate($0) },
                                         showDate: !c.timing, timeOnLine: true,
                                         me: c.me.flatMap { KText.isBlank($0) ? nil : $0 })
            } else {
                let row = RowContext(
                    grammar: Salience.grammar(ViewContext(filter: c.filter.map(parseFilter), singleWorkspace: c.singleWorkspace)),
                    expected: Expected(logins: c.me.map { [c.workspaceId: $0] } ?? [:]))
                context = row.metaContext(labelIds: c.tags.map(\.id), workspaceId: c.workspaceId, timing: c.timing, today: today, now: now)
            }
            context.is24 = true
            context.locale = posix
            let parts = rowMetaParts(task, context)
            let got = parts.map { Part(text: $0.text, role: $0.role.rawValue, kind: $0.kind.rawValue, tone: $0.tone.rawValue, colour: $0.colour, dot: $0.dot) }
            // The fixture leaves out what is at its default, as kotlinx does.
            let want = c.parts.map { Part(text: $0.text, role: $0.role, kind: $0.kind ?? "TEXT", tone: $0.tone ?? "PLAIN", colour: $0.colour, dot: $0.dot) }
            if got != want || rowMetaText(parts) != c.text {
                wrong.append("case \(i) filter \(c.filter ?? "-") due \(c.due ?? "-") \(c.dueTime ?? "") under \(c.listedUnder ?? "-")\n  got  \(rowMetaText(parts))\n  want \(c.text)")
            }
        }
        XCTAssertGreaterThanOrEqual(cases.count, 1500)
        XCTAssertEqual(wrong.count, 0, "of \(cases.count) rows; first:\n" + wrong.prefix(5).joined(separator: "\n"))
    }

    /// `RowContext.kt:105-126`: a rule that speaks to the due date lists its rows under today, a list
    /// it pins is not said, and `Salience.kt:192-200` weighs the list a rule names.
    func testARuleThatNamesAListDoesNotRepeatIt() {
        let g = Salience.grammar(ViewContext(filter: .all([.inList("l"), .prop(defId: BuiltIns.due, op: .lte, dateRel: .todayEnd)]),
                                             singleWorkspace: true))
        XCTAssertTrue(g.pinned.contains(.originList))
        XCTAssertFalse(g.subLine.contains(.originList))
        XCTAssertTrue(g.named.contains(.prop(BuiltIns.due)))
        XCTAssertFalse(g.named.contains(.prop(BuiltIns.deadline)))
    }

    /// What `metaTaskOf`, `buildLabelChips`, `LabelCanon.byId` (`LabelCanon.kt:54-57,86-90`) and the
    /// two origins (`Daos.kt:322-336`, `SmartListViewModel.kt:201-207`) hand a row. They are Android
    /// classes over Room, so these are read off the Kotlin rather than run.
    func testATasksFactsComeFromTheIndexAsAndroidBuildsThem() throws {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("rows-\(UUID())")
        defer { try? FileManager.default.removeItem(at: root) }
        let registry = WorkspaceRegistry(root: root)
        registry.add(WorkspaceEntry(id: "w1", name: "Team"))
        func store(_ id: String, _ createdAt: Int64, _ labels: [LabelDef], _ pages: [(String, String)]) throws -> WorkspaceStore {
            let store = WorkspaceStore(root: registry.dir(for: id), id: id)
            store.scaffold(name: id, now: createdAt)
            store.writeLabels(labels)
            for (file, text) in pages {
                try Data(text.utf8).write(to: store.root.appendingPathComponent("pages/\(file).md"))
            }
            return store
        }
        func page(_ id: String, _ title: String, _ type: String, _ extra: String, _ body: String) -> (String, String) {
            (id, "---\nid: \(id)\ntype: \(type)\ntitle: \(title)\n\(extra)modified_at: 2026-12-01T00:00:00Z\n---\n\n\(body)\n")
        }
        let chosen = LabelPalette.swatches.first { $0.light != LabelPalette.defaultFor("home") }!.light
        let local = try store("", 1000, [], [
            page("l", "Errands [[Bank|^x]]", "list", "color: Teal\n", "- [ ] Outer ^t1 #home #Home"),
            page("t1", "Outer", "task", "parent: l\n", "- [ ] Inner ^t2 due:2026-12-24T09:30:00Z @sai"),
        ])
        let team = try store("w1", 2000, [LabelDef(id: "w1:label:home", name: "Home", color: chosen)], [])
        let ix = WorkspaceIndex.read([local, team])
        let outer = try XCTUnwrap(ix.nodes["t1"]), inner = try XCTUnwrap(ix.nodes["t2"])

        // The colour somebody chose speaks for the tag, from whichever workspace holds it.
        XCTAssertEqual(ix.rowTags(outer), [MetaTag(id: "w1:label:home", name: "Home", colour: chosen)])
        let teal = LabelPalette.byName("Teal")?.light
        XCTAssertEqual(ix.parentList(of: outer)?.name, "Errands Bank")
        XCTAssertEqual(ix.parentList(of: inner)?.name, "Outer")
        XCTAssertEqual(ix.owningList(of: inner)?.name, "Errands [[Bank|^x]]")
        XCTAssertEqual(ix.owningList(of: inner)?.colour, teal)
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        let facts = ix.rowMetaTask(inner, list: ix.owningList(of: inner), calendar: utc)
        XCTAssertEqual(facts.due, LocalDate("2026-12-24"))
        XCTAssertEqual(facts.dueTime, 9 * 3600 + 30 * 60)
        XCTAssertEqual(facts.assignee, "sai")
        // `App.kt:235-236,288-289`: no dots at all while only one workspace is open.
        XCTAssertEqual(WorkspaceIndex.workspaceColours([("", "Personal", nil)]), [:])
        XCTAssertEqual(WorkspaceIndex.workspaceColours([("", "Personal", "Plum"), ("w1", "Team", nil)]),
                       ["": LabelPalette.byName("Plum")!.light, "w1": LabelPalette.defaultFor("Team")])
    }

    /// `RowMeta.kt:173-176`.
    func testTagsGiveWayFromTheEnd() {
        XCTAssertEqual(tagsToDrop(tagCount: 3, available: 100) { [200, 150, 90, 60][$0] }, 2)
        XCTAssertEqual(tagsToDrop(tagCount: 3, available: 10) { [200, 150, 90, 60][$0] }, 3)
        XCTAssertEqual(tagsToDrop(tagCount: 0, available: 10) { _ in 5 }, 0)
    }
}
