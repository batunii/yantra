import XCTest
@testable import YantraCore

/// W1: today's events on the Today widget.
final class TodayEventsTests: XCTestCase {
    private struct Thing: Decodable { let kind: String, id: String, title: String, start: String, end: String; let allDay: Bool; let task: String? }
    private struct Row: Decodable { let id: String; let due: String?; let timed: Bool?; let deadline: String? }
    private struct Case: Decodable { let today: String; let day: [Thing]; let open: [Row]; let done: [String]; let items: [String] }

    private let today = LocalDate("2026-03-04")!

    private func at(_ hour: Int, _ minute: Int = 0) -> LocalDateTime { LocalDateTime("2026-03-04T\(hour < 10 ? "0" : "")\(hour):\(minute < 10 ? "0" : "")\(minute)")! }

    private func ours(_ id: String, _ title: String, _ start: LocalDateTime, _ end: LocalDateTime, allDay: Bool = false, task: String? = nil) -> DayItem {
        .event(DayItem.EventItem(nodeId: id, title: title, start: start, end: end, allDay: allDay, location: nil, repeating: false, forTaskId: task,
                                 forTitle: nil, tint: nil, workspaceTint: nil, sortKey: allDay ? DayItem.allDayKey : start.secondOfDay))
    }
    private func theirs(_ id: String, _ title: String, _ start: LocalDateTime, _ end: LocalDateTime, allDay: Bool = false, task: String? = nil) -> DayItem {
        .device(DayItem.DeviceItem(nodeId: id, title: title, start: start, end: end, allDay: allDay, location: nil, color: nil, calendarName: nil, noteId: task,
                                   taskId: task, taskTitle: nil, uid: nil, repeating: false, eventId: "1", beginUtc: Date(), endUtc: Date(),
                                   sortKey: allDay ? DayItem.allDayKey : start.secondOfDay))
    }
    private func said(_ sections: [TodaySection]) -> [String] {
        sections.flatMap { s -> [String] in
            (s.header.map { [(s.urgent ? "! " : "# ") + $0] } ?? []) + s.items.map {
                switch $0 {
                case let .task(id): return "task \(id)"
                case let .event(e): return "event \(e.key)|\(e.title)|\(e.time.map(String.init) ?? "")|\(e.ours)"
                }
            }
        }
    }

    /// Android's own `widgetEvents`, `sittingTimes` and `groupToday` over 300 random days.
    func testAsAndroidListsIt() throws {
        let file = ConformanceTests.root.appendingPathComponent("calendar/today-widget.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        XCTAssertEqual(cases.count, 300)
        for (i, c) in cases.enumerated() {
            let today = try XCTUnwrap(LocalDate(c.today))
            let day: [DayItem] = try c.day.map { t in
                let start = try XCTUnwrap(LocalDateTime(t.start)), end = try XCTUnwrap(LocalDateTime(t.end))
                switch t.kind {
                case "event": return ours(t.id, t.title, start, end, allDay: t.allDay, task: t.task)
                case "device": return theirs(t.id, t.title, start, end, allDay: t.allDay, task: t.task)
                default: return .task(DayItem.TaskItem(nodeId: t.id, title: t.title, at: start, hasTime: !t.allDay, done: false, durationMin: nil,
                                                       sortKey: start.secondOfDay, orderKey: nil))
                }
            }
            let open: [TodayTask] = try c.open.map { r in
                var n = Node(id: r.id, workspaceId: "", parentId: "l", type: NodeType.task, title: r.id, rank: "i", done: false,
                             inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
                if let due = r.due {
                    n.due = DueSpec(r.timed == true ? .at(try XCTUnwrap(LocalDateTime(due)).instant()) : .allDay(try XCTUnwrap(LocalDate(due))))
                }
                n.deadline = r.deadline.flatMap { LocalDate($0) }
                return TodayTask(n, today: today)
            }
            let shown = Set(open.map(\.id))
            let got = TodayEvents.sections(open, done: c.done, events: TodayEvents.events(day, shown: shown), today: today,
                                           sittings: TodayEvents.sittings(day, shown: shown))
            XCTAssertEqual(said(got), c.items, "day \(i)")
        }
    }

    func testEventsAndTasksReadInClockOrder() {
        let events = TodayEvents.events([ours("lunch", "Lunch", at(13), at(14)), theirs("device:1", "Standup", at(9), at(10)),
                                         ours("trip", "Trip", at(0), at(23), allDay: true)], shown: [])
        let tasks = [TodayTask(id: "any", dueDate: today), TodayTask(id: "nine", dueDate: today, dueTime: 9 * 3600)]
        XCTAssertEqual(said(TodayEvents.sections(tasks, events: events, today: today)),
                       ["event trip|Trip||true", "event device:1|Standup|32400|false", "task nine", "event lunch|Lunch|46800|true", "task any"])
    }

    func testTheMeetingATaskIsTheNoteForIsThatTasksLine() {
        XCTAssertEqual(TodayEvents.events([theirs("device:1", "Demo", at(9), at(10), task: "t")], shown: ["t"]), [])
        XCTAssertEqual(TodayEvents.events([theirs("device:1", "Demo", at(9), at(10), task: "t")], shown: []).map(\.key), ["device:1"])
    }

    /// Only today's meetings are read, so last week's note on a weekly standup would otherwise claim this one.
    func testOnlyTodaysNoteIsAboutTodaysMeeting() {
        func task(_ id: String, due: LocalDate) -> Node {
            var n = Node(id: id, workspaceId: "", parentId: "l", type: NodeType.task, title: id, rank: "i", done: false,
                         inProgress: false, indent: 0, systemKey: nil, createdAt: 0)
            n.due = DueSpec(.allDay(due))
            n.external = ExternalRef("standup")
            return n
        }
        let meeting = DeviceEvent(instanceId: "1", uid: "standup", eventId: "1", title: "Standup", beginUtc: at(9).instant(), endUtc: at(10).instant(), allDay: false)
        func seen(_ nodes: [Node]) -> [String] {
            TodayEvents.events(TodayEvents.happening(nodes, device: [meeting], today: today), shown: Set(nodes.map(\.id))).map(\.title)
        }
        XCTAssertEqual(seen([]), ["Standup"])
        XCTAssertEqual(seen([task("last week", due: today.adding(days: -7))]), ["Standup"])
        XCTAssertEqual(seen([task("now", due: today)]), [], "that task is the line")
    }

    /// An event under OVERDUE would say it can be late.
    func testEventsAloneMakeTodayASection() {
        let events = TodayEvents.events([ours("e", "Demo", at(9), at(10))], shown: [])
        XCTAssertEqual(said(TodayEvents.sections([TodayTask(id: "old", dueDate: today.adding(days: -1), late: true)], done: ["d"], events: events, today: today)),
                       ["! OVERDUE · 1", "task old", "# TODAY", "event e|Demo|32400|true", "# DONE · 1", "task d"])
        XCTAssertEqual(said(TodayEvents.sections([], today: today)), [])
    }

    /// This app's own rule: the widget cannot be scrolled, so what is over makes room, and no more of
    /// it than is needed.
    func testWhatIsOverMakesRoom() {
        let events = TodayEvents.events([ours("trip", "Trip", at(0), at(23), allDay: true), ours("a", "A", at(8), at(9)), ours("b", "B", at(9), at(10)),
                                         ours("c", "C", at(11), at(12))], shown: [])
        let all = TodayEvents.sections([TodayTask(id: "t", dueDate: today)], events: events, today: today)
        func left(_ budget: Int, _ now: LocalDateTime) -> [String] {
            TodayEvents.fitting(all, budget: budget, now: now).flatMap(\.items).map {
                if case let .event(e) = $0 { return e.key }
                return "t"
            }
        }
        XCTAssertEqual(left(10, at(18)), ["trip", "a", "b", "c", "t"], "there is room for all of it")
        XCTAssertEqual(left(8, at(18)), ["trip", "b", "c", "t"])
        XCTAssertEqual(left(6, at(18)), ["trip", "c", "t"])
        XCTAssertEqual(left(6, at(9, 30)), ["trip", "b", "c", "t"], "only what is over")
        XCTAssertEqual(left(2, at(7)), ["trip", "a", "b", "c", "t"])
    }
}
