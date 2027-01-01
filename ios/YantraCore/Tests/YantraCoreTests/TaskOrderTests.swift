import XCTest
@testable import YantraCore

/// One task order across every view: `TaskOrderTest.kt`, and where each iPhone screen gets its rows.
final class TaskOrderTests: XCTestCase {

    private struct Row { var id: String; var key: OrderKey? }

    private let day: Int64 = 86_400_000

    private var rows: [Row] {
        [
            Row(id: "plain", key: OrderKey(started: false, priority: nil, due: nil)),
            Row(id: "low-soon", key: OrderKey(started: false, priority: "Low", due: 1 * day)),
            Row(id: "high-late", key: OrderKey(started: false, priority: "High", due: 9 * day)),
            Row(id: "medium-none", key: OrderKey(started: false, priority: "Medium", due: nil)),
            Row(id: "high-soon", key: OrderKey(started: false, priority: "high", due: 2 * day)),
            Row(id: "started", key: OrderKey(started: true, priority: nil, due: nil)),
        ]
    }

    private func sorted(_ rows: [Row], _ order: TaskOrder) -> [String] {
        TaskOrdering.sort(rows, by: order) { $0.key }.map(\.id)
    }

    func testPriorityThenDate() {
        XCTAssertEqual(sorted(rows, .priorityThenDate), ["started", "high-soon", "high-late", "medium-none", "low-soon", "plain"])
    }

    func testDateThenPriority() {
        XCTAssertEqual(sorted(rows, .dateThenPriority), ["started", "low-soon", "high-soon", "high-late", "medium-none", "plain"])
    }

    func testAsWrittenLeavesTheRowsExactlyAsTheyCame() {
        XCTAssertEqual(sorted(rows, .asWritten), rows.map(\.id))
        XCTAssertNil(TaskOrdering.comparator(.asWritten))
    }

    /// More rows than one sorted run, so a sort that is not stable would show here.
    func testEqualsKeepFileOrder() {
        let same = (1...500).map { Row(id: "t\($0)", key: OrderKey(started: false, priority: "Medium", due: 5 * day)) }
        XCTAssertEqual(sorted(same, .priorityThenDate), same.map(\.id))
        XCTAssertEqual(sorted(same, .dateThenPriority), same.map(\.id))
    }

    func testSortingTwiceChangesNothing() {
        for order in TaskOrder.allCases {
            let once = TaskOrdering.sort(rows, by: order) { $0.key }
            XCTAssertEqual(once.map(\.id), sorted(once, order))
        }
    }

    /// An event on a list page has no key: it sorts as a task with nothing set.
    func testARowWithNoKeySortsAsATaskWithNothingSet() {
        let mixed = [Row(id: "event", key: nil)] + rows
        XCTAssertEqual(sorted(mixed, .priorityThenDate).suffix(2), ["event", "plain"])
    }

    func testAPriorityIsReadByName() {
        XCTAssertEqual(TaskOrdering.priorityRank(" HIGH "), 0)
        XCTAssertEqual(TaskOrdering.priorityRank("medium"), 1)
        XCTAssertEqual(TaskOrdering.priorityRank("Low"), 2)
        XCTAssertEqual(TaskOrdering.priorityRank("Someday"), 3)
        XCTAssertEqual(TaskOrdering.priorityRank(nil), 3)
    }

    /// Stored under the names Android stores, and anything else is the default.
    func testAnUnknownStoredChoiceIsTheDefault() {
        XCTAssertEqual(TaskOrder.from(nil), .priorityThenDate)
        XCTAssertEqual(TaskOrder.from("SOMETHING_OLD"), .priorityThenDate)
        XCTAssertEqual(TaskOrder.from("DATE_THEN_PRIORITY"), .dateThenPriority)
        XCTAssertEqual(TaskOrder.allCases.map(\.rawValue), ["PRIORITY_THEN_DATE", "DATE_THEN_PRIORITY", "AS_WRITTEN"])
    }

    // MARK: the screens

    private func task(_ id: String, _ title: String? = nil, rank: Int = 0, priority: String? = nil, due: DueSpec? = nil,
                      deadline: String? = nil, started: Bool = false, updated: Int64 = 0) -> Node {
        var n = Node(id: id, workspaceId: "", parentId: "l", type: NodeType.task, title: title ?? id, rank: Rank.at(rank), done: false,
                     inProgress: started, indent: 0, systemKey: nil, createdAt: 0, due: due,
                     deadline: deadline.flatMap { LocalDate($0) }, priority: priority)
        n.updatedAt = updated
        return n
    }

    private func index(_ nodes: [Node]) -> WorkspaceIndex {
        var ix = WorkspaceIndex()
        ix.nodes["l"] = Node(id: "l", workspaceId: "", parentId: nil, type: NodeType.list, title: "L", rank: Rank.first, done: false,
                             inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
        for n in nodes { ix.nodes[n.id] = n }
        return ix
    }

    /// A list page takes `children(of:)`, whose order is the one tie-break there is (`Node.byRank`).
    func testAListPageTiesInTheOrderOfTheFile() {
        let ix = index([task("z", rank: 0), task("y", rank: 1, priority: "High"), task("x", rank: 2), task("w", rank: 3, started: true)])
        let page = ix.children(of: "l")
        XCTAssertEqual(TaskOrdering.sort(page, by: .priorityThenDate).map(\.id), ["w", "y", "z", "x"])
        // As written is the page exactly: a started task stays where it was put.
        XCTAssertEqual(TaskOrdering.sort(page, by: .asWritten).map(\.id), ["z", "y", "x", "w"])
    }

    func testASmartListSortsStartedThenTheOrderThenItsOwnRuleThenTheFile() {
        let soon = DueSpec(.allDay(LocalDate("2026-12-30")!)), late = DueSpec(.allDay(LocalDate("2027-01-30")!))
        let ix = index([
            task("a", "b", rank: 0), task("b", "a", rank: 1), task("b2", "a", rank: 2), task("c", "z", rank: 3, priority: "low", due: late),
            task("d", "y", rank: 4, priority: "low", due: soon), task("e", "x", rank: 5, priority: " HIGH "), task("f", "w", rank: 6, started: true),
        ])
        let def = SmartListDef(nodeId: "s", filterJson: #"{"kind":"type","type":"task"}"#, sortJson: #"[{"by":"title"}]"#)
        XCTAssertEqual(SmartListQuery.run(def, in: ix, order: .priorityThenDate).map(\.id), ["f", "e", "d", "c", "b", "b2", "a"])
        XCTAssertEqual(SmartListQuery.run(def, in: ix, order: .dateThenPriority).map(\.id), ["f", "d", "c", "e", "b", "b2", "a"])
        // As written leaves the rule's own sort in charge, as it always was.
        XCTAssertEqual(SmartListQuery.run(def, in: ix, order: .asWritten).map(\.id), SmartListQuery.run(def, in: ix).map(\.id))
        XCTAssertEqual(SmartListQuery.run(def, in: ix).map(\.id), ["f", "b", "b2", "a", "e", "d", "c"])
    }

    private let dublin = TimeZone(identifier: "Europe/Dublin")!

    private func at(_ s: String) -> DueSpec { DueSpec(.at(LocalDateTime(s)!.instant(in: dublin))) }

    private func aDay(_ nodes: [Node], _ order: TaskOrder) -> [String] {
        let day = LocalDate("2026-12-30")!
        return (CalendarBucketer.bucket(nodes: nodes, from: day, toExclusive: day.adding(days: 1), zone: dublin, order: order)[day] ?? []).map(\.nodeId)
    }

    func testADayKeepsTheClockFirstAndOrdersItsUntimedTasksByPriority() {
        func untimed(_ id: String, _ priority: String?) -> Node {
            task(id, priority: priority, due: DueSpec(.allDay(LocalDate("2026-12-30")!)))
        }
        let nodes = [untimed("a-low", "Low"), untimed("b-none", nil), untimed("c-high", "High"), task("z-at-nine", due: at("2026-12-30T09:00"))]
        XCTAssertEqual(aDay(nodes, .priorityThenDate), ["z-at-nine", "c-high", "a-low", "b-none"])
        XCTAssertEqual(aDay(nodes, .asWritten), ["z-at-nine", "a-low", "b-none", "c-high"])
    }

    /// An event has no priority, so beside one at the same minute it is the words that decide, and the
    /// tasks still keep their order among themselves. Whatever order the index hands them over in.
    func testAnEventAtTheSameMinuteDoesNotUpsetTheTasks() {
        guard case let .event(e) = PageCodec.decodeBlock("@ 2026-12-30T09:00/2026-12-30T10:00 Meeting ^m") else { return XCTFail() }
        var event = task("m", "meeting")
        event.type = NodeType.event; event.event = e
        let nodes = [event, task("alpha", priority: "Low", due: at("2026-12-30T09:00")), task("zeta", priority: "High", due: at("2026-12-30T09:00"))]
        for turn in 0..<3 {
            let given = Array(nodes[turn...] + nodes[..<turn])
            XCTAssertEqual(aDay(given, .priorityThenDate), ["zeta", "m", "alpha"])
        }
    }

    func testTheShelfOfTasksToPlanFollowsTheSameOrder() {
        let today = LocalDate("2026-12-30")!
        let tasks = [task("b"), task("a", priority: "Low"), task("c", priority: "High")]
        XCTAssertEqual(railShelves(tasks, today: today, order: .priorityThenDate)[.undated]?.map(\.id), ["c", "a", "b"])
        XCTAssertEqual(railShelves(tasks, today: today, order: .asWritten)[.undated]?.map(\.id), ["a", "b", "c"])
    }

    /// On the shelf a deadline stands in for a due; as written it is still soonest first.
    func testADeadlineStandsInForADueOnTheShelf() {
        let today = LocalDate("2026-12-30")!
        let tasks = [task("p", deadline: "2027-02-03"), task("q", due: DueSpec(.allDay(LocalDate("2027-02-02")!))),
                     task("r", deadline: "2027-02-01", started: false)]
        for order in TaskOrder.allCases {
            XCTAssertEqual(railShelves(tasks, today: today, order: order)[.other]?.map(\.id), ["r", "q", "p"], "\(order)")
        }
    }

    /// Two tasks of one name are in a different place at every launch unless something decides.
    func testTheShelfIsTheSameWhateverOrderTheIndexGives() {
        let today = LocalDate("2026-12-30")!
        let tasks = (0..<40).map { task("t\($0)", "Same", updated: Int64($0 % 4)) }
        for order in TaskOrder.allCases {
            let one = railShelves(tasks, today: today, order: order)[.undated]?.map(\.id)
            let other = railShelves(tasks.shuffled(), today: today, order: order)[.undated]?.map(\.id)
            XCTAssertEqual(one, other)
            XCTAssertEqual(one?.first, "t11")   // the last changed, then the lowest id
        }
    }

    func testSomedayIsTheUndatedShelf() {
        let ix = index([task("b"), task("a", priority: "Low"), task("c", priority: "High"), task("d", due: at("2026-12-30T09:00"))])
        XCTAssertEqual(WeekModel.someday(ix, order: .priorityThenDate).map(\.id), ["c", "a", "b"])
        XCTAssertEqual(WeekModel.someday(ix).map(\.id), ["a", "b", "c"])
    }

    func testTheCalendarWidgetKeepsTheOrderAndPutsDoneLast() {
        let day = LocalDate("2026-12-30")!
        func untimed(_ id: String, _ priority: String?, done: Bool = false) -> Node {
            var n = task(id, priority: priority, due: DueSpec(.allDay(day))); n.done = done; return n
        }
        let ix = index([untimed("a", nil), untimed("b", "High", done: true), untimed("c", "Low"), untimed("d", "High")])
        let data = CalendarWidgetBuilder.build(shape: .day, anchor: day, index: ix, rowLimit: 9, today: day, zone: dublin, order: .priorityThenDate)
        XCTAssertEqual(data.columns.first?.rows.map(\.title), ["d", "c", "a", "b"])
    }

    /// A row ticked on screen stays where the finger was, in whatever order the page is in.
    func testATickedRowHoldsItsPlace() {
        func n(_ id: String) -> Node {
            Node(id: id, workspaceId: "", parentId: nil, type: NodeType.task, title: id, rank: "a", done: false, inProgress: false,
                 indent: 0, systemKey: nil, createdAt: 0)
        }
        func ids(_ ticked: [String], _ open: [String], _ drawn: [String]) -> [String] {
            TaskOrdering.holding(ticked.map(n), in: open.map(n), drawn: drawn).map(\.id)
        }
        XCTAssertEqual(ids(["b"], ["a", "c"], ["a", "b", "c"]), ["a", "b", "c"])
        XCTAssertEqual(ids(["a"], ["b", "c"], ["a", "b", "c"]), ["a", "b", "c"])
        XCTAssertEqual(ids(["c", "b"], ["a", "d"], ["a", "b", "c", "d"]), ["a", "b", "c", "d"])
        XCTAssertEqual(ids(["x"], ["a"], ["a"]), ["a", "x"], "one never drawn goes last")
        XCTAssertEqual(ids([], ["b", "a"], ["a", "b"]), ["b", "a"])
    }
}
