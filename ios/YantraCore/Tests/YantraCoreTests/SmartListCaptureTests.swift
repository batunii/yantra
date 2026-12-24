import XCTest
@testable import YantraCore

/// A task made in a smart list carries what its rule needs, so it does not vanish from the view it
/// was added to. Kotlin's side of this needs Room and cannot be run here: the expectations are read
/// from `NodeRepository.captureIntoSmartList`, `SmartListRepository.addTask` and
/// `LabelRepository.attach` (data/repo/Repos.kt:535-560, 1060-1085, 870-875),
/// `applyOnCreateFor` (data/filter/Filter.kt:668-680) and `WorkspaceReconciler.resolveLabels`.
final class SmartListCaptureTests: XCTestCase {

    private var dirs: [URL] = []
    override func tearDown() { dirs.forEach { try? FileManager.default.removeItem(at: $0) } }

    private func workspace(id: String = "") -> (WorkspaceStore, WorkspaceWriter) {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("rule-\(UUID())")
        dirs.append(dir)
        let store = WorkspaceStore(root: dir, id: id)
        store.scaffold(name: "T", now: 0)
        return (store, WorkspaceWriter(store: store, device: "d"))
    }

    private func def(_ filter: String, stored: String? = nil) -> SmartListDef {
        SmartListDef(nodeId: "s", filterJson: filter, applyOnCreateJson: stored)
    }

    private let day = LocalDate(year: 2026, month: 12, day: 24)

    /// The stored copy was written when the rule was saved; the rule itself is what counts.
    func testTheStampIsReadFromTheRuleNotTheStoredCopy() {
        let ix = WorkspaceIndex()
        let d = def(#"{"kind":"prop","defId":"builtin-priority","op":"eq","text":"Low"}"#,
                    stored: #"[{"defId":"builtin-priority","text":"High"}]"#)
        XCTAssertEqual(ix.ruleStamp(d, today: day).priority, "Low")
        // Only text that is not JSON at all falls back to it.
        let broken = def("{", stored: #"[{"defId":"builtin-priority","text":"High"}]"#)
        XCTAssertEqual(ix.ruleStamp(broken, today: day).priority, "High")
    }

    func testDueDeadlinePriorityAndAssignee() {
        let d = def(#"{"kind":"all","filters":[{"kind":"prop","defId":"builtin-due","op":"lte","dateRel":"today_end"},{"kind":"prop","defId":"builtin-deadline","op":"eq","date":7},{"kind":"prop","defId":"builtin-priority","op":"eq","text":"High"},{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"sai","me":true}]}"#)
        let s = WorkspaceIndex().ruleStamp(d, today: day)
        XCTAssertEqual(s.due, DueSpec(.allDay(day)))
        XCTAssertEqual(s.deadline, day)
        XCTAssertEqual(s.priority, "High")
        XCTAssertEqual(s.assignee, "sai")
    }

    /// Saved with nobody signed in, "assigned to me" holds an empty login. `@` alone on a line reads
    /// back as part of the title, so nothing is written.
    func testAnEmptyLoginAssignsNobody() {
        let d = def(#"{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"","me":true}"#)
        XCTAssertNil(WorkspaceIndex().ruleStamp(d, today: day).assignee)
    }

    /// The label is found by its row id, `<workspace>:label:<name>`, and written as that row spells it
    /// — the registry's spelling if it has one, else the tag's.
    func testALabelRuleAttachesTheTag() throws {
        let (store, writer) = workspace()
        try writer.upsertLabel("Bug")
        let list = try writer.createTopLevel(type: NodeType.list, title: "L")
        _ = try writer.addBlock(to: list, type: NodeType.task, text: "old", labels: ["someday"])
        let ix = WorkspaceIndex.read(store)
        XCTAssertEqual(ix.ruleStamp(def(#"{"kind":"has_label","labelId":":label:bug"}"#)).labels, ["Bug"])
        XCTAssertEqual(ix.ruleStamp(def(#"{"kind":"has_label","labelId":":label:someday"}"#)).labels, ["someday"])
        // No such row here — another workspace's id, or a tag nobody has: nothing, as on Android.
        XCTAssertEqual(ix.ruleStamp(def(#"{"kind":"has_label","labelId":"w9:label:bug"}"#)).labels, [])
        XCTAssertEqual(ix.ruleStamp(def(#"{"kind":"has_label","labelId":":label:nope"}"#)).labels, [])
    }

    /// Across workspaces the merged index shows one label per name, but every workspace's row id has
    /// to be there to be found.
    func testALabelRowOfASharedWorkspaceIsFound() throws {
        let (local, localWriter) = workspace()
        let (shared, sharedWriter) = workspace(id: "w1")
        try localWriter.upsertLabel("bug")
        try sharedWriter.upsertLabel("Bug")
        let ix = WorkspaceIndex.read([local, shared])
        XCTAssertEqual(ix.ruleStamp(def(#"{"kind":"has_label","labelId":"w1:label:bug"}"#)).labels, ["Bug"])
        XCTAssertEqual(ix.ruleStamp(def(#"{"kind":"has_label","labelId":":label:bug"}"#)).labels, ["bug"])
    }

    /// Rule first, then what was typed; a typed tag the rule already gave is not written twice.
    func testTheTaskLineCarriesTheStamp() throws {
        let (store, writer) = workspace()
        try writer.upsertLabel("bug")
        let list = try writer.createTopLevel(type: NodeType.list, title: "L")
        let stamp = WorkspaceIndex.read(store).ruleStamp(
            def(#"{"kind":"all","filters":[{"kind":"prop","defId":"builtin-deadline","op":"eq","date":7},{"kind":"has_label","labelId":":label:bug"}]}"#),
            today: day)
        let id = try writer.addBlock(to: list, type: NodeType.task, text: "fix",
                                     labels: stamp.labels(adding: ["Bug", "ui"]), deadline: stamp.deadline, assignee: "ann")
        let page = try XCTUnwrap(store.readPage(list))
        XCTAssertEqual(page.blocks.map { PageCodec.encodeBlock($0) },
                       ["- [ ] fix ^\(id) deadline:2026-12-24 #bug #ui @ann"])
    }

    // MARK: the whole line, as the view's bar reads it

    /// `captureIntoSmartList` parses with no list names (data/repo/Repos.kt:545-549), so `~Work` is
    /// taken off the title and spent on nothing: the task goes to the view's home, with the rule.
    func testAListNamedInAViewIsIgnoredAndTheRuleStillApplies() throws {
        let (store, writer) = workspace()
        let home = try writer.createTopLevel(type: NodeType.list, title: "Home")
        let work = try writer.createTopLevel(type: NodeType.list, title: "Work")
        try writer.upsertLabel("bug")
        let d = SmartListDef(nodeId: "s", filterJson: #"{"kind":"all","filters":[{"kind":"has_label","labelId":":label:bug"},{"kind":"prop","defId":"builtin-priority","op":"eq","text":"High"}]}"#,
                             homeParentId: home)
        let made = try XCTUnwrap(WorkspaceIndex.read(store).viewCapture("fix it ~Work #ui !low 2027-01-05 6pm", def: d, people: [], today: day))
        XCTAssertEqual(made.home, home)
        let id = try writer.add(made)
        // Six in the evening here, written as an instant (PageCodec.kt:741) with its reminder.
        let six = try XCTUnwrap(Calendar.current.date(from: DateComponents(year: 2027, month: 1, day: 5, hour: 18)))
        XCTAssertEqual(store.readPage(home)?.blocks.map { PageCodec.encodeBlock($0) },
                       ["- [ ] fix it ^\(id) due:\(ISO8601DateFormatter().string(from: six))+r0 !Low #bug #ui"])
        XCTAssertEqual(store.readPage(work)?.blocks, [])
        XCTAssertEqual(store.readLabels().map(\.name).sorted(), ["bug", "ui"])
    }

    /// `SmartListRepository.addTask`: the home list, else the view's scope, else nothing
    /// (data/repo/Repos.kt:1060-1061). Android shows no capture bar for such a view
    /// (ui/smart/SmartListScreen.kt:370).
    func testAViewWithNowhereToPutATaskMakesNone() {
        let ix = WorkspaceIndex()
        let none = def(#"{"kind":"done","value":false}"#)
        XCTAssertNil(ix.viewCapture("x", def: none, people: [], today: day))
        XCTAssertNil(SmartListDef(nodeId: "s", filterJson: "{}").captureHome)
        XCTAssertEqual(SmartListDef(nodeId: "s", scopeRootId: "r", filterJson: "{}").captureHome, "r")
        XCTAssertEqual(SmartListDef(nodeId: "s", scopeRootId: "r", filterJson: "{}", homeParentId: "h").captureHome, "h")
        XCTAssertNil(ix.viewCapture("   ", def: SmartListDef(nodeId: "s", filterJson: "{}", homeParentId: "h"), people: [], today: day))
    }

    func testALinkNameResolvesOnlyWhenOneTaskAnswers() throws {
        let (store, writer) = workspace()
        let list = try writer.createTopLevel(type: NodeType.list, title: "Call Bob")
        let bob = try writer.addBlock(to: list, type: NodeType.task, text: "Call Bob")
        _ = try writer.addBlock(to: list, type: NodeType.task, text: "Twin")
        _ = try writer.addBlock(to: list, type: NodeType.task, text: "twin")
        let ix = WorkspaceIndex.read(store)
        XCTAssertEqual(ix.linkIds(for: "after [[call BOB]], [[Twin]] and [[nobody]]"), ["call bob": bob])
        XCTAssertEqual(ix.linkIds(for: "no links here"), [:])
        let d = SmartListDef(nodeId: "s", filterJson: #"{"kind":"all","filters":[]}"#, homeParentId: list)
        let made = ix.viewCapture("after [[call bob]]", def: d, people: [], links: ix.linkIds(for: "after [[call bob]]"), today: day)
        XCTAssertEqual(made?.title, "after " + Links.encode(label: "call bob", targetId: bob))
    }

    struct TypedCase: Decodable { let typed, title: String; let date, time, priority, assignee: String?; let labels: [String] }

    /// 500 random lines through Android's own `CaptureParse` (`conformance/tools/oracle.sh`).
    func testRandomLinesAreReadAsAndroidReadsThem() throws {
        let cases = try JSONDecoder().decode([TypedCase].self, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent("capture/typed-random.json")))
        XCTAssertEqual(cases.count, 500)
        let d = SmartListDef(nodeId: "s", filterJson: #"{"kind":"all","filters":[]}"#, homeParentId: "h")
        var wrong: [String] = []
        for c in cases {
            let made = WorkspaceIndex().viewCapture(c.typed, def: d, people: ["sai", "Batunii"], links: ["call bob": "9f1e"], today: day)
            // A blank title makes no task.
            if KText.isBlank(c.title) { if made != nil { wrong.append("\(c.typed.debugDescription): made a task") }; continue }
            var date: String?, time: String?
            switch made?.due?.value {
            case let .allDay(x)?: date = x.description
            case let .at(t)?:
                date = LocalDate.of(t).description
                let k = Calendar.current.dateComponents([.hour, .minute], from: t)
                time = String(format: "%02d:%02d", k.hour!, k.minute!)
            case nil: break
            }
            let mine: [String?] = [made?.title, date, time, made?.priority, made?.assignee, made.map { $0.labels.joined(separator: ",") }]
            let theirs: [String?] = [c.title, c.date, c.time, c.priority, c.assignee, c.labels.joined(separator: ",")]
            let got = mine.map { $0 ?? "-" }, want = theirs.map { $0 ?? "-" }
            if got != want { wrong.append("\(c.typed.debugDescription): \(got) vs \(want)") }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(4))")
    }
}
