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

    /// What the builder does with nothing touched: `RuleForm` read, held as sets of chips, and written.
    private func saved(_ f: Filter, _ more: [RuleLine] = []) -> Filter {
        let form = RuleForm(reading: f)
        return form.with(sets: form.sets.map { $0 + more }).filter(RuleForm.Saving())
    }

    /// The first save may put the clauses in the builder's order, and drop what an operator never reads
    /// (`RuleConformanceTests` holds those bytes to Android's). After that a rule is settled: opening it
    /// again writes the same bytes.
    func testSavingASavedRuleWritesTheSameBytes() throws {
        for c in try rules() {
            let once = saved(parseFilter(FilterJSON.encode(saved(parseFilter(c.input)))))
            XCTAssertEqual(FilterJSON.encode(saved(parseFilter(FilterJSON.encode(once)))), FilterJSON.encode(once), c.name)
        }
    }

    /// Neither opening nor an edit may lose a clause or change one. The one exception is Android's own:
    /// a rule that says both open and done has one Show here, and keeps the last it said.
    func testAnEditKeepsEveryClauseItDidNotTouch() throws {
        for c in try rules() {
            let before = parseFilter(c.written)
            let after = saved(before, [.priority(.isOne, ["Medium-edit"])])
            let old = clauses(before), new = clauses(after)
            let dones = old.filter { if case .done = $0 { return true }; return false }
            for clause in old where !new.contains(clause) && !(dones.contains(clause) && clause != dones.last) {
                XCTFail("\(c.name): \(c.written) lost \(FilterJSON.encode(clause))")
                break
            }
        }
    }

    /// The clauses that pick tasks, however the builder groups them: the parts of an all-of or an any-of,
    /// but never what is inside a `not`. Workspaces are compared by id: the builder holds them as one set,
    /// with one slug each. Of a property only what its operator reads is compared — "has a date" with a
    /// stray number beside it is "has a date", and both apps write it so — and a title asking for no
    /// words asks for nothing.
    private func clauses(_ f: Filter) -> [Filter] {
        func bare(_ f: Filter) -> Filter {
            switch f {
            case let .inWorkspace(w, _): return .inWorkspace(w)
            case let .prop(defId, op, _, _, _, _, _, _, _) where op == .isSet || op == .notSet: return .prop(defId: defId, op: op)
            case let .prop(defId, op, _, _, _, _, _, _, true) where defId == BuiltIns.assignee: return .prop(defId: defId, op: op, me: true)
            case let .prop(defId, op, _, _, _, _, _, day?, _): return .prop(defId: defId, op: op, day: day)
            case let .prop(defId, op, _, _, _, _, dateRel?, _, _): return .prop(defId: defId, op: op, dateRel: dateRel)
            case let .not(x): return .not(bare(x))
            case let .all(fs): return .all(fs.map(bare))
            case let .anyOf(fs): return .anyOf(fs.map(bare))
            default: return f
            }
        }
        switch f {
        case let .all(fs), let .anyOf(fs): return fs.flatMap(clauses)
        case .type(NodeType.task): return []
        case let .title(words, _) where KText.isBlank(words): return []
        default: return [bare(f)]
        }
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
