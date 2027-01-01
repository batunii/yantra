import XCTest
@testable import YantraCore

/// S4: what a view says about the workspaces its rule names and this phone does not have.
final class AbsentWorkspacesTests: XCTestCase {
    private struct Named: Decodable { let id: String; let slug: String? }
    private struct Case: Decodable { let rule: String; let open: [Named]; let absent: [Named]; let notes: [String] }

    /// Android's own `workspacesAbsent` and `absenceNotes` over 300 random rules.
    func testAsAndroidSaysIt() throws {
        let file = ConformanceTests.root.appendingPathComponent("meta/absent-random.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        XCTAssertEqual(cases.count, 300)
        for c in cases {
            let absent = parseFilter(c.rule).workspacesAbsent(c.open.map { Place(id: $0.id, slug: $0.slug) })
            XCTAssertEqual(absent, c.absent.map { NamedWorkspace(id: $0.id, slug: $0.slug) }, c.rule)
            XCTAssertEqual(absenceNotes(absent), c.notes, c.rule)
        }
    }

    func testTheSentences() {
        XCTAssertEqual(absenceNotes([]), [])
        XCTAssertEqual(absenceNotes([NamedWorkspace(id: "x", slug: "someone/else")]),
                       ["someone/else isn't on this device — tasks from it aren't shown here."])
        XCTAssertEqual(absenceNotes([NamedWorkspace(id: "x", slug: "a/b"), NamedWorkspace(id: "y", slug: "c/d")]),
                       ["a/b, c/d aren't on this device — tasks from them aren't shown here."])
        XCTAssertEqual(absenceNotes([NamedWorkspace(id: "x")]),
                       ["This view was made on another device and names a workspace by an id this phone doesn't use. Open the rules and pick the workspace again."])
        XCTAssertEqual(absenceNotes([NamedWorkspace(id: "x"), NamedWorkspace(id: "y")]),
                       ["This view was made on another device and names 2 workspaces by ids this phone doesn't use. Open the rules and pick the workspaces again."])
    }

    /// The whole way down, from the view's stored rule to the one text on its page.
    func testAViewSaysIt() {
        var ix = WorkspaceIndex()
        ix.places = [Place(id: ""), Place(id: "here", slug: "me/notes")]
        func view(_ clauses: [Filter]) -> String? {
            ix.smartLists["v"] = SmartListDef(nodeId: "v", filterJson: FilterJSON.encode(Filter.all(clauses)))
            return ix.absence(ofView: "v")
        }
        XCTAssertNil(view([.inWorkspace("elsewhere", slug: "Me/Notes")]), "open here under another id")
        XCTAssertEqual(view([.inWorkspace("a", slug: "them/work"), .inWorkspace("b", slug: nil)]),
                       "them/work isn't on this device — tasks from it aren't shown here. "
                       + "This view was made on another device and names a workspace by an id this phone doesn't use. Open the rules and pick the workspace again.")
        XCTAssertNil(ix.absence(ofView: "a list"))
    }
}
