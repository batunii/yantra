import XCTest
@testable import YantraCore

/// The week Home has the lines Android's has, in its order.
///
/// `conformance/calendar/week-random.json` is Android's own answer (`tools/Week.kt`): `WeekModel.kt`
/// and `RailBuckets.kt` over random days. A bigger run:
///
///     bash conformance/tools/oracle.sh week /tmp/week.json 20000
///     YANTRA_WEEKS=/tmp/week.json swift test --filter WeekModelTests
final class WeekModelTests: XCTestCase {

    private struct Item: Decodable {
        var day: String; var kind: String; var id: String; var title: String; var minute: Int; var sortKey: Int
        var done: Bool?; var hasTime: Bool?; var allDay: Bool?; var forTaskId: String?
    }
    private struct Pending: Decodable { var key: Int64; var section: String?; var title: String; var nodeId: String? }
    private struct Loose: Decodable { var id: String; var title: String; var due: String?; var deadline: String?; var priority: String?; var started: Bool? }
    private struct At: Decodable, Equatable { var week: String; var day: String? }
    private struct Top: Decodable { var first: Int; var from: Int; var count: Int }
    private struct Case: Decodable {
        var today: String; var opened: String?; var items: [Item]; var pending: [Pending]; var tasks: [Loose]; var order: String; var shelves: [String: [String]]
        var lines: [String]; var someday: [String]; var heads: [Int]; var weeks: [Int]; var places: [At?]; var asked: [String]; var top: [Top]
        var window: [String]; var left: String?; var open: [String]; var names: [String]; var withoutSat: [String]
    }

    private func item(_ i: Item) -> DayItem {
        let start = LocalDateTime(date: LocalDate(i.day)!, hour: i.minute / 60, minute: i.minute % 60)
        let end = start.adding(seconds: 3600)
        switch i.kind {
        case "task":
            return .task(.init(nodeId: i.id, title: i.title, at: start, hasTime: i.hasTime ?? false, done: i.done ?? false,
                               durationMin: nil, sortKey: i.sortKey))
        case "event":
            return .event(.init(nodeId: i.id, title: i.title, start: start, end: end, allDay: i.allDay ?? false, location: nil,
                                repeating: false, forTaskId: i.forTaskId, forTitle: nil, tint: nil, workspaceTint: nil, sortKey: i.sortKey))
        default:
            return .device(.init(nodeId: i.id, title: i.title, start: start, end: end, allDay: i.allDay ?? false, location: nil,
                                 color: nil, calendarName: nil, noteId: nil, taskId: nil, taskTitle: nil, uid: nil, repeating: false,
                                 eventId: "0", beginUtc: Date(timeIntervalSince1970: 0), endUtc: Date(timeIntervalSince1970: 0), sortKey: i.sortKey))
        }
    }

    private func line(_ l: PageLine) -> String {
        if case let .dated(_, .task(t)) = l { return "\(l.key)|\(t.hasTime)|\(t.at.hour * 60 + t.at.minute)" }
        return l.key
    }

    func testEveryPageHasTheLinesAndroidHas() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_WEEKS"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("calendar/week-random.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        let posix = Locale(identifier: "en_US_POSIX")
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        var wrong: [String] = []
        for (n, c) in cases.enumerated() {
            let today = LocalDate(c.today)!
            let window = WeekModel.window(today)
            var days: CalendarDays = [:]
            // The bucketer hands each day over already in order; here the order is the fixture's.
            for i in c.items { days[LocalDate(i.day)!, default: []].append(item(i)) }
            let pending = c.pending.map { PendingLine(key: $0.key, section: $0.section.flatMap { LocalDate($0) }, title: $0.title, nodeId: $0.nodeId) }
            let lines = WeekModel.dayLines(window, days, pending: pending, today: today, opened: c.opened.flatMap { LocalDate($0) })
            var ix = WorkspaceIndex()
            for (at, t) in c.tasks.enumerated() {
                var node = Node(id: t.id, workspaceId: "", parentId: nil, type: NodeType.task, title: t.title, rank: "a", done: false,
                                inProgress: false, indent: 0, systemKey: nil, createdAt: 0,
                                due: t.due.flatMap { LocalDate($0) }.map { DueSpec(.allDay($0)) }, deadline: t.deadline.flatMap { LocalDate($0) })
                node.updatedAt = Int64(1000 - at)
                node.priority = t.priority
                node.inProgress = t.started ?? false
                ix.nodes[t.id] = node
            }
            let order = try XCTUnwrap(TaskOrder(rawValue: c.order))
            let someday = WeekModel.somedayLines(WeekModel.someday(ix, order: order), pending: pending)
            var problems: [String] = []
            func check<T: Equatable>(_ what: String, _ got: T, _ want: T) { if got != want { problems.append("\(what)\n   got  \(got)\n   want \(want)") } }
            check("lines", lines.map(line), c.lines)
            check("someday", someday.map(line), c.someday)
            // Every shelf of the calendar's rail. Equal titles are Android's query order on both sides.
            let rail = railShelves(Array(ix.nodes.values), today: today, zone: utc.timeZone, order: order)
            check("shelves", rail.reduce(into: [String: [String]]()) { $0["\($1.key)".uppercased()] = $1.value.map(\.id) }, c.shelves)
            check("window", [window.first!.description, window.last!.description, "\(window.count)"], c.window)
            check("left", WeekModel.leftToday(days[today] ?? []), c.left)
            check("open", window.filter { WeekModel.hasOpen(days[$0] ?? []) }.map(\.description), c.open)
            check("withoutSat", WeekModel.withoutSatTasks(days[today] ?? []).map(\.nodeId), c.withoutSat)
            let asked = c.asked.map { LocalDate($0)! }
            check("heads", asked.map { WeekModel.headIndex(lines, $0) }, c.heads)
            check("weeks", asked.map { WeekModel.weekIndex(lines, WeekModel.mondayOf($0)) }, c.weeks)
            check("places", c.top.map { t -> At? in
                let first = t.first < lines.count ? lines[t.first] : nil
                let near = Array(lines.dropFirst(t.from).prefix(t.count))
                return WeekModel.placeInView(first, near).map { At(week: $0.week.description, day: $0.day?.description) }
            }, c.places)
            check("names", asked.map { day -> String in
                let week = WeekModel.weekOf(day)
                return "\(WeekModel.monthTitle(week, today, locale: posix))/\(WeekModel.weekName(week, today) ?? "null")/"
                    + "\(Dates.weekSpan(week, locale: posix))/\(Dates.dayName(day, today, locale: posix))/\(Dates.besideName(day, today, locale: posix))"
            }, c.names)
            if !problems.isEmpty { wrong.append("case \(n) today \(c.today)\n  " + problems.joined(separator: "\n  ")) }
        }
        XCTAssertGreaterThanOrEqual(cases.count, 300)
        XCTAssertEqual(wrong.count, 0, "of \(cases.count); first:\n" + wrong.prefix(2).joined(separator: "\n"))
    }
}

/// Order and words inside a day, read off `CalendarModel.kt:415,433` and `WeekHome.kt:584-590`.
final class WeekDayOrderTests: XCTestCase {

    func testADaySortsByTheWordsAsShownInUtf16Order() {
        let day = LocalDate("2026-12-24")!
        func task(_ id: String, _ title: String) -> Node {
            Node(id: id, workspaceId: "", parentId: nil, type: NodeType.task, title: title, rank: "a", done: false, inProgress: false,
                 indent: 0, systemKey: nil, createdAt: 0, due: DueSpec(.allDay(day)))
        }
        let days = CalendarBucketer.bucket(nodes: [task("a", "\u{FF21}"), task("b", "\u{1D400}"), task("c", "[[Zed|^x]]"), task("d", "Zebra")],
                                           from: day, toExclusive: day.adding(days: 1))
        // Zebra, the link read as "Zed", then the surrogate pair before the full-width letter.
        XCTAssertEqual(days[day]?.map(\.nodeId), ["d", "c", "b", "a"])
    }

    func testTodaysNoteSaysWhatIsLeftAndBooked() {
        let at = LocalDateTime(date: LocalDate("2026-12-24")!)
        let open = DayItem.task(.init(nodeId: "a", title: "a", at: at, hasTime: false, done: false, durationMin: nil, sortKey: 0))
        XCTAssertEqual(WeekModel.todayNote([open], bookedMinutes: 140), "1 to go · 2h 20m booked")
        XCTAssertEqual(WeekModel.todayNote([], bookedMinutes: 45), "45m booked")
        XCTAssertNil(WeekModel.todayNote([], bookedMinutes: 0))
    }

    /// `CalendarViewModel.write`: the day written on is the due, unless the line named one.
    /// The phone's calendar setting gives the time zone and nothing else: a `LocalDate` is ISO's,
    /// as `java.time`'s is, so a Buddhist year never reaches a file and a day is not read as one.
    func testAPhoneOnAnotherCalendarStillCountsDaysAsIsoDoes() throws {
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(identifier: "UTC")!
        var buddhist = Calendar(identifier: .buddhist); buddhist.timeZone = utc.timeZone
        let day = try XCTUnwrap(LocalDate("2026-12-24"))
        let noon = try XCTUnwrap(utc.date(from: DateComponents(year: 2026, month: 12, day: 24, hour: 12)))
        XCTAssertEqual(LocalDate.of(noon, buddhist), day)
        XCTAssertEqual(day.startOfDay(buddhist), day.startOfDay(utc))
        XCTAssertEqual(day.adding(days: 8, buddhist), LocalDate("2027-01-01"))
        let read = CaptureParse.parse("call 3pm", today: day)
        let three = try XCTUnwrap(utc.date(from: DateComponents(year: 2026, month: 12, day: 24, hour: 15)))
        XCTAssertEqual(WeekModel.dueOnDay(read, current: read.due(), day: day, calendar: buddhist)?.value, .at(three))
    }

    func testALineWrittenOnADayIsDueThen() {
        let day = LocalDate(year: 2026, month: 12, day: 29)
        let today = LocalDate(year: 2026, month: 12, day: 24)
        func due(_ line: String, _ on: LocalDate?) -> DueSpec? {
            let read = CaptureParse.parse(line, today: today)
            return WeekModel.dueOnDay(read, current: read.due(), day: on)
        }
        XCTAssertEqual(due("buy milk", day), DueSpec(.allDay(day)))
        XCTAssertNil(due("buy milk tomorrow", day), "a typed date wins")
        XCTAssertNil(due("buy milk", nil), "Someday has no date to give")
        var at = DateComponents(); at.year = 2026; at.month = 12; at.day = 29; at.hour = 18
        let six = due("call 6pm", day)
        XCTAssertEqual(six?.value, .at(Calendar.current.date(from: at)!))
        XCTAssertEqual(six?.reminders, CaptureParse.parse("call 6pm", today: today).due()?.reminders ?? [])
    }
}
