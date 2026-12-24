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
}
