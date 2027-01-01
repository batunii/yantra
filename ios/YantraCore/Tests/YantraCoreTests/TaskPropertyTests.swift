import XCTest
@testable import YantraCore

/// A task's properties as its page shows them (`PropertyRow` in PropertyPills.kt, `chipForKind` in Chips.kt).
final class TaskPropertyTests: XCTestCase {

    private func task(_ change: (inout Node) -> Void = { _ in }) -> Node {
        var n = Node(id: "t", workspaceId: "", parentId: nil, type: NodeType.task, title: "T", rank: "", done: false,
                     inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
        change(&n)
        return n
    }

    func testWhatATaskHasComesBeforeWhatItCould() {
        XCTAssertEqual(TaskProperty.row(of: task()).set, [])
        XCTAssertEqual(TaskProperty.row(of: task()).unset.map(\.name), ["Assignee", "Deadline", "Due", "Priority"])
        let some = task { $0.priority = "High"; $0.deadline = LocalDate("2027-01-04") }
        XCTAssertEqual(TaskProperty.row(of: some).set, [.deadline, .priority])
        XCTAssertEqual(TaskProperty.row(of: some).unset, [.assignee, .due])
        let all = task {
            $0.priority = "Low"; $0.deadline = LocalDate("2027-01-04"); $0.assignee = "x"
            $0.due = DueSpec(.allDay(LocalDate("2027-01-04")!))
        }
        XCTAssertEqual(TaskProperty.row(of: all).set, TaskProperty.allCases)
        XCTAssertEqual(TaskProperty.row(of: all).unset, [])
    }

    func testADeadlineCountsDown() {
        let today = LocalDate("2027-01-01")!
        let said = ["2027-01-04", "2027-01-02", "2027-01-01", "2026-12-31", "2026-12-20"].map { day -> String in
            let d = LocalDate(day)!
            return "\(TaskProperty.countdown(to: d, today: today)) \(TaskProperty.standing(deadline: d, today: today))"
        }
        XCTAssertEqual(said, ["3d left none", "1d left none", "Due today warn", "1d over overdue", "12d over overdue"])
    }

    /// Late is by the day: a time that has passed today is still today's.
    func testADueDateIsColouredOnlyWhenItSaysSomething() {
        let today = LocalDate("2027-01-01")!
        XCTAssertEqual(TaskProperty.standing(due: LocalDate("2026-12-31")!, today: today), .overdue)
        XCTAssertEqual(TaskProperty.standing(due: today, today: today), .due)
        XCTAssertEqual(TaskProperty.standing(due: LocalDate("2027-01-02")!, today: today), TaskProperty.Standing.none)
    }

    func testAPriorityIsOneOfTheWorkspacesOwn() {
        XCTAssertEqual(TaskProperty.priorities(in: WorkspaceStore.builtInProperties()).map(\.name), ["High", "Medium", "Low"])
        let own = PropertyDef(id: BuiltIns.priority, name: "Priority", kind: "select",
                              config: FilterJSON.encode(SelectConfig(options: [SelectOption(name: "Now"), SelectOption(name: "High")])))
        let options = TaskProperty.priorities(in: [own] + WorkspaceStore.builtInProperties())
        XCTAssertEqual(options.map(\.name), ["Now", "High"])
        // Written by hand as `!high`, it is High. One that is no option is as it was written.
        XCTAssertEqual(TaskProperty.spelled("high", options), "High")
        XCTAssertEqual(TaskProperty.spelled("soonish", options), "soonish")
        // A file that cannot be read still leaves something to choose.
        XCTAssertEqual(TaskProperty.priorities(in: []).map(\.name), ["High", "Medium", "Low"])
        let broken = PropertyDef(id: BuiltIns.priority, name: "Priority", kind: "select", config: "{")
        XCTAssertEqual(TaskProperty.priorities(in: [broken]).map(\.name), ["High", "Medium", "Low"])
    }
}
