import XCTest
@testable import YantraCore

/// A rule is a file, the file syncs, and the phone at the other end may be running last month's build or
/// next month's — `ARuleSurvivesOtherBuildsTest.kt`, and the builder's half of
/// `AViewFindsItsWorkspaceOnAnyPhoneTest.kt`.
final class RuleFormTests: XCTestCase {

    private let due = BuiltIns.due, deadline = BuiltIns.deadline
    private let dublin = TimeZone(identifier: "Europe/Dublin")!
    private func instant(_ s: String) -> Date { LocalDateTime(s)!.instant(in: dublin) }
    private func millis(_ s: String) -> Int64 { TaskOrdering.millis(instant(s)) }
    private var saving: RuleForm.Saving { RuleForm.Saving(now: instant("2026-12-16T10:00"), zone: dublin, me: "shrey") }

    private func scoped(_ clauses: String...) -> String {
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"any","filters":["# + clauses.joined(separator: ",") + "]}]}"
    }

    // MARK: 1. what was already on disk

    /// Rules exactly as earlier builds wrote them: the seeded Today, and one of each thing the old
    /// builder made.
    private let old = [
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"any","filters":[{"kind":"prop","defId":"builtin-due","op":"lte","dateRel":"today_end"},{"kind":"prop","defId":"builtin-deadline","op":"lte","dateRel":"today_end"}]}]}"#,
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"prop","defId":"builtin-priority","op":"eq","text":"High"}]}"#,
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"in_progress","value":true},{"kind":"prop","defId":"builtin-due","op":"lt","dateRel":"today_start"}]}"#,
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":true},{"kind":"any","filters":[{"kind":"has_label","labelId":"w:label:work"},{"kind":"has_label","labelId":"w:label:home"}]},{"kind":"not","filter":{"kind":"has_label","labelId":"w:label:someday"}}]}"#,
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"any","filters":[{"kind":"in_list","listId":"a"},{"kind":"in_list","listId":"b"}]},{"kind":"in_workspace","workspaceId":"w1"}]}"#,
        #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false},{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"sai"},{"kind":"prop","defId":"builtin-deadline","op":"is_set"},{"kind":"prop","defId":"builtin-due","op":"not_set"}]}"#,
        #"{"kind":"all","filters":[{"kind":"prop","defId":"x","op":"gte","number":3.0},{"kind":"prop","defId":"y","op":"eq","bool":true},{"kind":"prop","defId":"builtin-due","op":"gt","date":1700000000000},{"kind":"prop","defId":"builtin-priority","op":"neq","text":"Low"}]}"#,
    ]

    /// The builder must not change a rule merely by opening and saving it — the commonest way to damage
    /// one. Through the sets too, which is how the chips hold it.
    func testOpeningAnOldRuleAndSavingItChangesNothing() {
        // The last is not builder-shaped (no type clause to begin with); the rest are.
        for json in old.prefix(6) {
            let form = RuleForm(reading: parseFilter(json))
            XCTAssertEqual(FilterJSON.encode(form.with(sets: form.sets).filter(saving)), json)
        }
    }

    func testTheShippedTodayReadsAsTwoLinesEitherOfWhichIsEnough() {
        let form = RuleForm(reading: parseFilter(old[0]))
        XCTAssertEqual(form.show, .open)
        XCTAssertEqual(form.match, .any)
        XCTAssertEqual(form.lines, [.date(RuleDate(due, .onOrBefore)), .date(RuleDate(deadline, .onOrBefore))])
        XCTAssertEqual(form.lines[0].words(), ["Due", "on or before", "today"])
    }

    func testWhatTheBuilderCannotDrawItKeeps() {
        let form = RuleForm(reading: parseFilter(old[6]))
        XCTAssertEqual(form.lines.count, 4)
        for line in form.lines { guard case .raw = line else { return XCTFail("\(line)") } }
        // Each still says something a person can read.
        XCTAssertEqual(form.lines[3].words(), ["Priority", "is set, and not", "Low"])
        guard case let .all(was) = parseFilter(old[6]), case let .all(back) = form.filter(saving) else { return XCTFail() }
        XCTAssertEqual(Array(back.dropFirst()), was)
    }

    // MARK: 2. what this build writes

    private var everyLine: [RuleLine] {
        var out: [RuleLine] = []
        for op in DateOp.allCases {
            out.append(.date(RuleDate(due, op, .weekday(4), until: .weekday(5), span: .nextWeek)))
            out.append(.date(RuleDate(deadline, op, .today, until: .days(3), span: .last30)))
        }
        for day in [DayRef.days(1), .days(-1), .days(14), DayRef(rel: .weekStart), DayRef(rel: .weekEnd, n: 1),
                    DayRef(rel: .monthStart, n: 1), DayRef(rel: .monthEnd), .on(LocalDate("2027-01-09")!)] {
            out.append(.date(RuleDate(due, .before, day)))
        }
        for span in DaySpan.allCases { out.append(.date(RuleDate(due, .within, span: span))) }
        out += [.priority(.isOne, ["High"]), .priority(.isOne, ["High", "Low"]), .priority(.atLeast, ["High", "Medium"]),
                .priority(.isNot, ["Low"]), .priority(.none), .priority(.any)]
        for who in Who.allCases { out.append(.assignee(who, name: who == .person ? "sai" : "")) }
        out += [.assignee(.me, not: true), .assignee(.person, name: "sai", not: true)]
        for pick in LabelPick.allCases { out.append(.labels(pick, ["w:label:a", "w:label:b"])) }
        out += [.labels(.any, ["w:label:a"]), .lists(.any, ["l1"]), .lists(.any, ["l1", "l2"]), .lists(.none, ["l1"]), .lists(.none, ["l1", "l2"]),
                .title("invoice"), .title("invoice", not: true)]
        for op in SubtaskOp.allCases { out.append(.subtasks(op)) }
        out += [.time(.some), .time(.none), .time(.atLeast, minutes: 90), .time(.lessThan, minutes: 15), .started(true), .started(false),
                .group([.priority(.isOne, ["High"]), .date(RuleDate(due, .overdue))]), .group([.title("x"), .labels(.none, ["w:label:a"])])]
        return out
    }

    /// Every line, through the tree, through JSON, back through the tree, and back to the same line.
    func testEveryLineTheBuilderCanMakeComesBackAsItself() {
        for line in everyLine {
            for match in RuleForm.Match.allCases {
                let form = RuleForm(show: .open, workspaces: ["w1"], match: match, lines: [line, .subtasks(.isNotOne)])
                let json = FilterJSON.encode(form.filter(saving))
                let back = RuleForm(reading: parseFilter(json))
                var want = form
                want.lines = form.lines.map(normal)
                XCTAssertEqual(back, want, json)
                XCTAssertEqual(FilterJSON.encode(back.filter(saving)), json, "written twice is written the same")
            }
        }
    }

    /// What a line is allowed to turn into: the fields its operator does not use are not stored.
    private func normal(_ line: RuleLine) -> RuleLine {
        switch line {
        case let .date(d):
            switch d.op {
            case .between: return .date(RuleDate(d.defId, .between, d.day, until: d.until))
            case .within: return .date(RuleDate(d.defId, .within, span: d.span))
            // "Before today" and "overdue" are one clause; it reads back under the plainer name.
            case .before where d.day == .today: return .date(RuleDate(d.defId, .overdue))
            default: return .date(d.op.days == 1 ? RuleDate(d.defId, d.op, d.day) : RuleDate(d.defId, d.op))
            }
        case let .group(lines): return .group(lines.map(normal))
        default: return line
        }
    }

    func testADayThatMovesIsSavedBesideTheInstantAnOlderBuildWillUse() {
        func at(_ op: Op, _ day: DayRef) -> String { FilterJSON.encode(Filter.onDay(due, op, day, now: saving.now, zone: dublin)) }
        XCTAssertEqual(at(.lt, .weekday(5)),
                       #"{"kind":"prop","defId":"builtin-due","op":"lt","date":\#(millis("2026-12-18T00:00")),"day":{"rel":"weekday","n":5}}"#)
        // On or before: the day's last instant, so an older build includes Friday at 23:30 too.
        XCTAssertEqual(at(.lte, .weekday(5)),
                       #"{"kind":"prop","defId":"builtin-due","op":"lte","date":\#(millis("2026-12-19T00:00") - 1),"day":{"rel":"weekday","n":5}}"#)
        // Today needs no new word at all: older builds have always had one, and theirs moves.
        XCTAssertEqual(at(.lte, .today), #"{"kind":"prop","defId":"builtin-due","op":"lte","dateRel":"today_end"}"#)
        XCTAssertEqual(at(.gte, .on(LocalDate("2027-01-09")!)),
                       #"{"kind":"prop","defId":"builtin-due","op":"gte","date":\#(millis("2027-01-09T00:00")),"day":{"date":"2027-01-09"}}"#)
    }

    func testMeIsSavedBesideTheLoginItWas() {
        XCTAssertEqual(FilterJSON.encode(Filter.assignedToMe("shrey")), #"{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"shrey","me":true}"#)
        // Nobody signed in is an empty login, not a comparison with nothing.
        XCTAssertEqual(FilterJSON.encode(Filter.assignedToMe(nil)), #"{"kind":"prop","defId":"builtin-assignee","op":"eq","text":"","me":true}"#)
    }

    // MARK: 3. what a newer build writes

    func testAClauseFromANewerBuildIsKeptWhole() {
        let json = #"{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"estimate","op":"gte","minutes":30,"deep":{"a":[1,2]}},{"kind":"all","filters":[],"newer":{"kind":"mood","is":"grim"}},{"kind":"prop","defId":"builtin-due","op":"sometime_soon"},{"kind":"done","value":false}]}"#
        let f = parseFilter(json)
        XCTAssertTrue(f.hasUnknown)
        XCTAssertFalse(parseFilter(old[0]).hasUnknown)
        let form = RuleForm(reading: f)
        XCTAssertEqual(form.show, .open)
        XCTAssertEqual(form.lines.count, 3)
        XCTAssertEqual(form.lines[0].words(), ["A condition", "from a newer Yantra"])
        let saved = FilterJSON.encode(form.with(sets: form.sets).filter(saving))
        for kept in [#""kind":"estimate","op":"gte","minutes":30,"deep":{"a":[1,2]}"#, #""newer":{"kind":"mood","is":"grim"}"#, #""op":"sometime_soon""#] {
            XCTAssertTrue(saved.contains(kept), kept)
        }
    }

    /// Kotlin keeps `started` beside an explicit open-or-done as a line of its own.
    func testStartedBesideDoneIsNotDropped() {
        for done in [true, false] {
            let form = RuleForm(reading: .all([.type(NodeType.task), .done(done), .inProgress(true)]))
            XCTAssertEqual(form.show, done ? .done : .open)
            XCTAssertEqual(form.lines, [.started(true)])
        }
        XCTAssertEqual(RuleForm(reading: .all([.type(NodeType.task), .inProgress(true)])).show, .started)
    }

    func testAnotherTypeClauseIsNotTurnedIntoTask() {
        XCTAssertEqual(RuleForm(reading: parseFilter(#"{"kind":"all","filters":[{"kind":"type","value":"note"}]}"#)).lines, [.raw(.type("note"))])
    }

    // MARK: workspaces

    func testTheBuilderWritesBothNamesOfAWorkspace() {
        func last(_ form: RuleForm, _ slugs: [String: String]) -> Filter? {
            guard case let .all(fs) = form.filter(RuleForm.Saving(slugs: slugs)) else { return nil }
            return fs.last
        }
        let slugs = ["here-napkin": "Napkin-Studio/napkin", "here-notes": "shrey/notes"]
        XCTAssertEqual(last(RuleForm(workspaces: ["here-napkin"]), slugs), .inWorkspace("here-napkin", slug: "Napkin-Studio/napkin"))
        XCTAssertEqual(last(RuleForm(workspaces: ["here-notes", "here-napkin"]), slugs),
                       .anyOf([.inWorkspace("here-napkin", slug: "Napkin-Studio/napkin"), .inWorkspace("here-notes", slug: "shrey/notes")]))
        // Personal is "" everywhere and is never given one.
        XCTAssertEqual(last(RuleForm(workspaces: [""]), ["x": "o/x"]), .inWorkspace(""))
    }

    /// Opening an old rule on a phone where its ids are still good, and saving, is what gives it its
    /// names — and a workspace this phone cannot place keeps the one it had.
    func testSavingRepairsNamesAndKeepsTheOnesItCannotPlace() {
        let notes = #"{"kind":"in_workspace","workspaceId":"here-notes"}"#, far = #"{"kind":"in_workspace","workspaceId":"far","slug":"someone/else"}"#
        let form = RuleForm(reading: parseFilter(scoped(far, notes)))
        XCTAssertEqual(form.workspaces, ["far", "here-notes"])
        XCTAssertEqual(FilterJSON.encode(form.filter(RuleForm.Saving(slugs: ["here-notes": "shrey/notes"]))),
                       scoped(far, #"{"kind":"in_workspace","workspaceId":"here-notes","slug":"shrey/notes"}"#))
    }

    // MARK: the words

    func testALineReadsAsASentence() {
        let names = RuleNames(label: { ["a": "work", "b": "home"][$0] }, list: { ["l": "Errands"][$0] })
        func say(_ line: RuleLine) -> String { line.words(names).joined(separator: " · ") }
        XCTAssertEqual(say(.date(RuleDate(due, .before, .weekday(5)))), "Due · before · Friday")
        XCTAssertEqual(say(.date(RuleDate(due, .between, .weekday(4), until: .weekday(5)))), "Due · between · Thursday and Friday")
        XCTAssertEqual(say(.date(RuleDate(deadline, .within, span: .nextWeek))), "Deadline · in · next week")
        XCTAssertEqual(say(.date(RuleDate(due, .overdue))), "Due · overdue")
        XCTAssertEqual(say(.date(RuleDate(due, .noDate))), "Due · has no date")
        XCTAssertEqual(say(.labels(.any, ["a", "b"])), "Label · any of · work, home")
        XCTAssertEqual(say(.labels(.none, ["a", "gone"])), "Label · none of · work, a deleted label")
        XCTAssertEqual(say(.labels(.any)), "Label · any of · …")
        XCTAssertEqual(say(.lists(.any, ["l"])), "List · is · Errands")
        XCTAssertEqual(say(.priority(.atLeast, ["High", "Medium"])), "Priority · at least · Medium")
        XCTAssertEqual(say(.priority(.none)), "Priority · none")
        XCTAssertEqual(say(.assignee(.me)), "Assignee · is · me")
        XCTAssertEqual(say(.assignee(.person, name: "sai", not: true)), "Assignee · is not · sai")
        XCTAssertEqual(say(.title("invoice")), "Title · contains · invoice")
        XCTAssertEqual(say(.subtasks(.hasNone)), "Subtasks · has no")
        XCTAssertEqual(say(.time(.atLeast, minutes: 90)), "Time spent · at least · 1h 30m")
        XCTAssertEqual(say(.started()), "Status · is · started")

        XCTAssertEqual(dayWords(.days(1)), "tomorrow")
        XCTAssertEqual(dayWords(.days(-3)), "3 days ago")
        XCTAssertEqual(dayWords(.days(10)), "in 10 days")
        XCTAssertEqual(dayWords(DayRef(rel: .weekEnd, n: 1)), "the end of next week")
        XCTAssertEqual(dayWords(DayRef(rel: .monthStart)), "the start of this month")
        XCTAssertEqual(dayWords(.on(LocalDate("2027-01-09")!)), "9 Jan 2027")
    }

    func testAtLeastReadsBackByTheWorkspacesOwnOrderOfPriorities() {
        let f = RuleForm(lines: [.priority(.atLeast, ["Urgent", "High"])]).filter(saving)
        XCTAssertEqual(RuleForm(reading: f, priorities: ["Urgent", "High", "Low"]).lines, [.priority(.atLeast, ["Urgent", "High"])])
        // By the default order those two are not the top of anything; still the same rule, said as "is".
        XCTAssertEqual(RuleForm(reading: f).lines, [.priority(.isOne, ["Urgent", "High"])])
    }

    // MARK: the file

    /// The order somebody chose and the list the view is fenced to are not the builder's to replace.
    func testSavingKeepsTheSortAndTheScope() {
        let was = SmartListDef(nodeId: "n", scopeRootId: "root", filterJson: old[1], sortJson: #"[{"by":"title"}]"#, homeParentId: "inbox")
        let def = RuleForm(reading: was.filter!).definition(replacing: was, nodeId: "n", homeParentId: "l", saving: saving)
        XCTAssertEqual(def, SmartListDef(nodeId: "n", scopeRootId: "root", filterJson: old[1], sortJson: #"[{"by":"title"}]"#, homeParentId: "l",
                                         applyOnCreateJson: #"[{"defId":"builtin-priority","text":"High"}]"#))
        let new = RuleForm().definition(replacing: nil, nodeId: "n", homeParentId: nil, saving: saving)
        XCTAssertEqual(new.sortJson, #"[{"by":"created","desc":true}]"#)
        XCTAssertNil(new.scopeRootId)
        XCTAssertNil(new.applyOnCreateJson)
    }

    func testADatedRuleSortsByThatDate() {
        XCTAssertEqual(RuleForm(lines: [.title("x"), .date(RuleDate(deadline, .overdue))]).defaultSort, [SortSpec(by: .propDate, defId: deadline)])
        // No date is not a date to sort by.
        XCTAssertEqual(RuleForm(lines: [.date(RuleDate(due, .noDate))]).defaultSort, [SortSpec(by: .created, desc: true)])
    }

    /// The seeded Today is the rule most likely to be opened in the builder.
    func testTheSeededRulesSurviveARoundTrip() {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("smart-\(UUID())")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = WorkspaceStore(root: dir, id: "")
        store.scaffold(name: "T", now: 0)
        WorkspaceSeeder.seed(store)
        let defs = store.readSmartLists()
        XCTAssertEqual(defs.count, 2)
        for def in defs {
            let form = RuleForm(reading: parseFilter(def.filterJson))
            XCTAssertEqual(form.with(sets: form.sets).definition(replacing: def, nodeId: def.nodeId, homeParentId: def.homeParentId, saving: saving), def)
        }
    }

    // MARK: clauses the writer would write differently are kept as they are

    private func kept(_ clause: Filter, line: UInt = #line) {
        let rule = Filter.all([.type(NodeType.task), .done(false), clause])
        XCTAssertEqual(RuleForm(reading: rule).filter(), rule, line: line)
    }

    /// Dropping "assigned to nobody in particular" widens the list to everybody's tasks.
    func testAnAssigneeThatIsNotAPlainLoginIsKept() {
        for login in ["", " ", "@bob", " bob"] {
            kept(.prop(defId: BuiltIns.assignee, op: .eq, text: login))
            kept(.not(.prop(defId: BuiltIns.assignee, op: .eq, text: login)))
        }
        XCTAssertEqual(RuleForm(reading: .all([.prop(defId: BuiltIns.assignee, op: .eq, text: "bob")])).lines, [.assignee(.person, name: "bob")])
    }

    func testATitleWithSpacesAroundItIsKept() {
        for words in ["", " ", " tea", "tea "] { kept(.title(words, not: false)); kept(.title(words, not: true)) }
        XCTAssertEqual(RuleForm(reading: .all([.title("tea", not: false)])).lines, [.title("tea")])
    }

    /// Two that cannot both hold match nothing. Keeping the last would match half the workspace.
    func testClausesThatContradictEachOtherAreBothKept() {
        for clash in [[Filter.done(false), .done(true)], [.inWorkspace("a", slug: nil), .inWorkspace("b", slug: nil)],
                      [.anyOf([.inWorkspace("a", slug: nil), .inWorkspace("b", slug: nil)]), .inWorkspace("c", slug: nil)]] {
            guard case let .all(saved) = RuleForm(reading: .all(clash)).filter() else { return XCTFail() }
            for clause in clash { XCTAssertTrue(saved.contains(clause), "\(clause) was lost from \(saved)") }
        }
        XCTAssertEqual(RuleForm(reading: .all([.done(true), .done(true)])).lines, [])
    }
}
