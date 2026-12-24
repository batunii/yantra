import XCTest
@testable import YantraCore

/// Opening a smart list in the builder and saving it must not lose or change anything Android wrote.
/// The rules are Kotlin's own output (conformance/meta/filters*.json).
final class SmartListPreservationTests: XCTestCase {

    private struct Case: Decodable { let name: String; let input: String; let written: String }

    private func rules() throws -> [Case] {
        try ["meta/filters.json", "meta/filters-random.json"].flatMap {
            try JSONDecoder().decode([Case].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent($0)))
        }
    }

    /// What `SmartListBuilder.load` then `save` does with nothing touched.
    private func saved(_ f: Filter) -> Filter {
        let d = SmartListRule.decode(f)
        return SmartListRule.save(original: f, show: d.show, conds: d.conds, extras: d.extras, workspaces: Set(d.workspaces))
    }

    func testSavingAnUntouchedRuleWritesTheSameBytes() throws {
        for c in try rules() {
            XCTAssertEqual(FilterJSON.encode(saved(parseFilter(c.input))), c.written, c.name)
        }
    }

    /// An edit re-orders the clauses, as Android's own builder does, but none may vanish or change.
    func testAnEditKeepsEveryClauseItDidNotTouch() throws {
        for c in try rules() {
            let before = parseFilter(c.written)
            let d = SmartListRule.decode(before)
            let added = Cond(defId: BuiltIns.priority, op: .eq, text: "Medium-edit")
            let after = SmartListRule.save(original: before, show: d.show, conds: d.conds + [added], extras: d.extras,
                                           workspaces: Set(d.workspaces))
            let old = clauses(before), new = clauses(after)
            for clause in old where !new.contains(clause) {
                XCTFail("\(c.name): \(c.written) lost \(FilterJSON.encode(clause))")
                break
            }
        }
    }

    /// The parts of a rule that the builder may move but not alter. `type == task` is re-added, the
    /// workspace wrapper is opened, and workspaces are compared by id: like `RuleForm`, the builder
    /// holds them as one set, with one slug each (their slugs are tested below).
    private func clauses(_ f: Filter) -> [Filter] {
        let parts: [Filter]
        if case let .all(fs) = f { parts = fs } else { parts = [f] }
        return parts.flatMap { p -> [Filter] in
            if case let .anyOf(fs) = p, !fs.isEmpty, fs.allSatisfy({ if case .inWorkspace = $0 { return true }; return false }) { return fs }
            return [p]
        }.map { p -> Filter in
            if case let .inWorkspace(w, _) = p { return .inWorkspace(w) }
            return p
        }.filter { $0 != .type(NodeType.task) }
    }

    func testAnEditKeepsAWorkspaceSlug() {
        let f = parseFilter(#"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"in_workspace","workspaceId":"w9","slug":"owner/name"}]}"#)
        let d = SmartListRule.decode(f)
        let after = SmartListRule.save(original: f, show: .open, conds: d.conds, extras: d.extras, workspaces: Set(d.workspaces))
        XCTAssertEqual(FilterJSON.encode(after),
                       #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"in_workspace","workspaceId":"w9","slug":"owner/name"}]}"#)
    }

    /// Android's "Overdue" and "on or before Friday" have no control here; they are carried, not
    /// shown as a condition that says something else.
    func testAConditionTheFormCannotShowIsCarried() {
        for json in [#"{"kind":"prop","defId":"builtin-due","op":"lt","dateRel":"today_start"}"#,
                     #"{"kind":"prop","defId":"builtin-due","op":"lte","date":1798070400000,"day":{"rel":"weekday","n":5}}"#,
                     #"{"kind":"prop","defId":"builtin-due","op":"eq","date":1798070400000}"#,
                     #"{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"sai","me":true}"#] {
            let f = parseFilter(json)
            let d = SmartListRule.decode(f)
            XCTAssertTrue(d.conds.isEmpty, json)
            XCTAssertEqual(d.extras, [f], json)
        }
    }

    /// Kotlin keeps `started` beside an explicit open-or-done as a clause of its own (RuleForm.from).
    func testDoneBesideStartedIsNotDropped() {
        let json = #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":true},{"kind":"in_progress","value":true}]}"#
        let d = SmartListRule.decode(parseFilter(json))
        XCTAssertEqual(d.show, .done)
        XCTAssertEqual(d.extras, [.inProgress(true)])
    }

    func testAnotherTypeClauseIsNotTurnedIntoTask() {
        let f = parseFilter(#"{"kind":"all","filters":[{"kind":"type","value":"note"}]}"#)
        XCTAssertEqual(SmartListRule.decode(f).extras, [.type("note")])
    }

    /// The list's own file: the order somebody chose and the list it is fenced to are not the
    /// builder's to replace (`SmartListBuilder.kt` save, `Repos.kt` defFor).
    func testSavingKeepsTheSortAndTheScope() {
        let old = SmartListDef(nodeId: "n", scopeRootId: "root", filterJson: #"{"kind":"done","value":false}"#,
                               sortJson: #"[{"by":"title"}]"#, homeParentId: "inbox")
        let def = SmartListRule.definition(replacing: old, nodeId: "n", filter: old.filter!, conds: [], homeParentId: "inbox")
        XCTAssertEqual(def.sortJson, old.sortJson)
        XCTAssertEqual(def.scopeRootId, "root")
        XCTAssertEqual(def.filterJson, old.filterJson)

        let new = SmartListRule.definition(replacing: nil, nodeId: "n", filter: .all([.done(false)]), conds: [], homeParentId: nil)
        XCTAssertEqual(new.sortJson, #"[{"by":"created","desc":true}]"#)
        XCTAssertNil(new.scopeRootId)
    }

    // MARK: asking a rule with parts from a newer build

    private func index() -> (WorkspaceIndex, String) {
        var ix = WorkspaceIndex()
        ix.nodes["t"] = Node(id: "t", workspaceId: "", parentId: "l", type: NodeType.task, title: "a", rank: "i", done: false,
                             inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
        return (ix, "t")
    }

    /// A clause nothing here can read is no condition (`FilterCompiler.kt:208-209`, `1=1`), and `not`
    /// turns that over like any other (`FilterCompiler.kt:103-107`): the view shows what Android shows.
    func testAClauseNobodyCanReadIsNoCondition() {
        let (ix, t) = index()
        for (json, ids) in [
            (#"{"kind":"moon_phase"}"#, [t]),
            (#"{"kind":"not","filter":{"kind":"moon_phase"}}"#, []),
            (#"{"kind":"not","filter":{"kind":"in_list","listId":"elsewhere"}}"#, [t]),
            (#"{"kind":"not","filter":{"kind":"any","filters":[{"kind":"in_list","listId":"a"},{"kind":"in_list","listId":"b"}]}}"#, [t]),
            (#"{"kind":"all","filters":[],"newer":{"kind":"title","contains":"zzz"}}"#, []),
        ] {
            let def = SmartListDef(nodeId: "s", filterJson: json)
            XCTAssertEqual(SmartListQuery.run(def, in: ix).map(\.id), ids, json)
        }
    }
}
