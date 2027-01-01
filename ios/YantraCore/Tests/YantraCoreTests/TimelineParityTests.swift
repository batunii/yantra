import XCTest
@testable import YantraCore

/// The day's hours do what Android's do: a drag, what it writes, the strip above, the tray below.
///
/// `conformance/calendar/timeline-random.json` is Android's own answer (`tools/Timeline.kt`). A bigger run:
///
///     bash conformance/tools/oracle.sh timeline /tmp/timeline.json 20000
///     YANTRA_TIMELINE=/tmp/timeline.json swift test --filter TimelineParityTests
final class TimelineParityTests: XCTestCase {

    private struct Drag: Decodable {
        var zone: String; var day: String; var lines: [String]; var id: String; var start: Int; var end: Int
        var grab: String; var by: Int; var moved: [Int]; var landed: [Int]; var after: [String]
    }
    private struct Sit: Decodable { var lines: [String]; var task: String; var start: String; var minutes: Int; var after: [String] }
    private struct Thing: Decodable {
        var kind: String; var id: String; var start: String; var end: String; var allDay: Bool; var hasTime: Bool; var duration: Int?
    }
    private struct Day: Decodable { var day: String; var things: [Thing]; var strip: [String]; var blocks: [[String]] }
    private struct TrayTask: Decodable { var id: String; var title: String; var due: String?; var deadline: String?; var priority: String?; var started: Bool }
    private struct Tray: Decodable {
        var today: String; var day: String; var order: String; var tasks: [TrayTask]
        var shelves: [String: [String]]; var chips: [String]; var empty: [String: String]
    }
    private struct Cases: Decodable { var drags: [Drag]; var sits: [Sit]; var days: [Day]; var trays: [Tray] }

    private func cases() throws -> Cases {
        let file = ProcessInfo.processInfo.environment["YANTRA_TIMELINE"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("calendar/timeline-random.json")
        return try JSONDecoder().decode(Cases.self, from: Data(contentsOf: file))
    }

    /// A workspace of one list page, and the page put back to these lines each time it is asked.
    private func workspace() throws -> (WorkspaceWriter, (_ set: [String]) -> Void, () -> [String]) {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("timeline-\(UUID())")
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let store = WorkspaceStore(root: dir, id: "")
        store.scaffold(name: "Timeline", now: 1)
        func set(_ lines: [String]) {
            store.writePage(PageDoc(id: "list", type: NodeType.list, parent: nil, title: "List",
                                    modifiedAt: Date(timeIntervalSince1970: 0), device: nil, blocks: lines.map(PageCodec.decodeBlock)))
        }
        return (WorkspaceWriter(store: store, device: nil), set, { store.readPage("list")?.blocks.map(PageCodec.encodeBlock) ?? [] })
    }

    private func at(_ day: LocalDate, _ minute: Int) -> LocalDateTime { LocalDateTime(date: day).adding(seconds: minute * 60) }

    func testADragMovesStretchesSnapsAndWritesAsAndroidDoes() throws {
        let drags = try cases().drags
        XCTAssertGreaterThanOrEqual(drags.count, 600)
        var wrong: [String] = [], late = 0
        let (w, set, lines) = try workspace()
        for (n, c) in drags.enumerated() {
            let held = BlockDrag(nodeId: c.id, startMinute: c.start, endMinute: c.end, grab: try XCTUnwrap(BlockGrab(rawValue: c.grab)))
            let moved = held.stretched(c.by), landed = moved.snapped()
            if [moved.startMinute, moved.endMinute] != c.moved { wrong.append("case \(n): held \([moved.startMinute, moved.endMinute]), Android \(c.moved)") }
            // The one difference, on purpose: see `BlockDrag.snapped`.
            if c.landed[1] > TimelineLayout.minutesInDay {
                late += 1
                if [landed.startMinute + 15, landed.endMinute + 15] != c.landed { wrong.append("case \(n): late, landed \(landed), Android \(c.landed)") }
                continue
            }
            if [landed.startMinute, landed.endMinute] != c.landed { wrong.append("case \(n): landed \([landed.startMinute, landed.endMinute]), Android \(c.landed)") }
            // Let go where it was: neither app writes it (`BlockHold.release`).
            if c.landed == [c.start, c.end] { continue }
            set(c.lines)
            let day = try XCTUnwrap(LocalDate(c.day))
            try w.setSpan(c.id, from: at(day, c.landed[0]), to: at(day, c.landed[1]), zone: try XCTUnwrap(TimeZone(identifier: c.zone)))
            if lines() != c.after { wrong.append("case \(n): wrote\n  \(lines())\n  Android\n  \(c.after)") }
        }
        XCTAssertLessThan(late, drags.count / 20, "the case iOS settles differently is meant to be rare")
        XCTAssertEqual(wrong.count, 0, "of \(drags.count); first:\n" + wrong.prefix(3).joined(separator: "\n"))
    }

    func testASittingIsWrittenUnderItsTaskAsOnAndroid() throws {
        var wrong: [String] = []
        let (w, set, lines) = try workspace()
        for (n, c) in try cases().sits.enumerated() {
            set(c.lines)
            let start = try XCTUnwrap(LocalDateTime(c.start))
            let id = try w.addSitting(for: c.task, on: "list", from: start, to: start.adding(seconds: c.minutes * 60))
            let after = lines().map { $0.replacingOccurrences(of: "^" + id, with: "^new") }
            if after != c.after { wrong.append("case \(n):\n  \(after)\n  Android\n  \(c.after)") }
        }
        XCTAssertEqual(wrong.count, 0, "first:\n" + wrong.prefix(2).joined(separator: "\n"))
    }

    func testTheStripAndTheBlocksAreAndroids() throws {
        func item(_ t: Thing) throws -> DayItem {
            let start = try XCTUnwrap(LocalDateTime(t.start)), end = try XCTUnwrap(LocalDateTime(t.end))
            switch t.kind {
            case "task": return .task(.init(nodeId: t.id, title: t.id, at: start, hasTime: t.hasTime, done: false, durationMin: t.duration, sortKey: 0))
            case "event":
                return .event(.init(nodeId: t.id, title: t.id, start: start, end: end, allDay: t.allDay, location: nil, repeating: false,
                                    forTaskId: nil, forTitle: nil, tint: nil, workspaceTint: nil, sortKey: 0))
            default: return .device(device(t.id, start, end, allDay: t.allDay))
            }
        }
        var wrong: [String] = []
        for (n, c) in try cases().days.enumerated() {
            let laid = TimelineLayout.forDay(try c.things.map(item), day: try XCTUnwrap(LocalDate(c.day)))
            if laid.allDay.map(\.nodeId) != c.strip { wrong.append("case \(n): strip \(laid.allDay.map(\.nodeId)), Android \(c.strip)") }
            let blocks = laid.blocks.map { [$0.item.nodeId, "\($0.startMinute)", "\($0.endMinute)", "\($0.column)", "\($0.columns)"] }
            if blocks != c.blocks { wrong.append("case \(n): blocks \(blocks), Android \(c.blocks)") }
        }
        XCTAssertEqual(wrong.count, 0, "first:\n" + wrong.prefix(3).joined(separator: "\n"))
    }

    func testTheTraysShelvesChipsAndWordsAreAndroids() throws {
        let utc = TimeZone(identifier: "UTC")!, posix = Locale(identifier: "en_US_POSIX")
        var wrong: [String] = []
        for (n, c) in try cases().trays.enumerated() {
            let today = try XCTUnwrap(LocalDate(c.today)), day = try XCTUnwrap(LocalDate(c.day))
            var nodes: [Node] = []
            for (i, t) in c.tasks.enumerated() {
                var node = Node(id: t.id, workspaceId: "", parentId: nil, type: NodeType.task, title: t.title, rank: "a", done: false,
                                inProgress: t.started, indent: 0, systemKey: nil, createdAt: 0,
                                due: t.due.flatMap { LocalDate($0) }.map { DueSpec(.at(LocalDateTime(date: $0).instant(in: utc))) },
                                deadline: t.deadline.flatMap { LocalDate($0) })
                node.updatedAt = Int64(1000 - i)
                node.priority = t.priority
                nodes.append(node)
            }
            let shelves = railShelves(nodes, today: today, zone: utc, planning: day, order: try XCTUnwrap(TaskOrder(rawValue: c.order)))
            var problems: [String] = []
            func check<T: Equatable>(_ what: String, _ got: T, _ want: T) { if got != want { problems.append("\(what): \(got), Android \(want)") } }
            check("shelves", shelves.reduce(into: [String: [String]]()) { $0["\($1.key)".uppercased()] = $1.value.map(\.id) }, c.shelves)
            check("chips", RailTray.chips(shelves, day: day, today: today, locale: posix).map { $0.count > 0 ? "\($0.name)  \($0.count)" : $0.name }, c.chips)
            let empty = shelves.keys.reduce(into: [String: String]()) {
                $0["\($1)".uppercased()] = RailTray.emptyWords($1, day: day, today: today, locale: posix)
            }
            check("empty", empty, c.empty)
            if !problems.isEmpty { wrong.append("case \(n) today \(c.today) day \(c.day)\n  " + problems.joined(separator: "\n  ")) }
        }
        XCTAssertEqual(wrong.count, 0, "first:\n" + wrong.prefix(2).joined(separator: "\n"))
    }
}

/// Somebody else's meeting, for the tests here.
func device(_ id: String, _ start: LocalDateTime, _ end: LocalDateTime, allDay: Bool = false) -> DayItem.DeviceItem {
    .init(nodeId: id, title: id, start: start, end: end, allDay: allDay, location: nil, color: nil, calendarName: nil, noteId: nil,
          taskId: nil, taskTitle: nil, uid: nil, repeating: false, eventId: "0", beginUtc: Date(timeIntervalSince1970: 0),
          endUtc: Date(timeIntervalSince1970: 0), sortKey: 0)
}

/// The parts of a drag that are the phone's own: the finger, the slop, what letting go means.
/// Read from `BlockChip`, `EdgeHandles` and `TapTargets` in `TimelineView.kt`.
final class BlockHoldTests: XCTestCase {

    private let day = LocalDate("2027-01-04")!
    private func block(_ from: Int, _ to: Int, _ column: Int = 0, _ columns: Int = 1, id: String = "x") -> TimedBlock {
        let start = LocalDateTime(date: day).adding(seconds: from * 60), end = LocalDateTime(date: day).adding(seconds: to * 60)
        return TimedBlock(item: .event(.init(nodeId: id, title: id, start: start, end: end, allDay: false, location: nil, repeating: false,
                                             forTaskId: nil, forTitle: nil, tint: nil, workspaceTint: nil, sortKey: 0)),
                          startMinute: from, endMinute: to, column: column, columns: columns)
    }

    /// The block stays under the finger however slowly it goes: a point at a time adds up to the same
    /// place as one long pull. (Android drops each event's share of a minute, so a slow drag lags.)
    func testASlowDragArrivesWhereAFastOneDoes() throws {
        let b = block(9 * 60, 10 * 60)
        var slow = try XCTUnwrap(BlockHold(b, grab: .move, at: 570, hourHeight: 60)), fast = slow
        for y in stride(from: 570.0, through: 690, by: 0.4) { slow.move(to: y, hourHeight: 60) }
        slow.move(to: 690, hourHeight: 60)
        fast.move(to: 690, hourHeight: 60)
        XCTAssertEqual(slow.drag.startMinute, 11 * 60)
        XCTAssertEqual(slow.release(among: [b]), .write(BlockDrag(nodeId: "x", startMinute: 660, endMinute: 720, grab: .move)))
        XCTAssertEqual(slow.release(among: [b]), fast.release(among: [b]))
    }

    /// A hold that goes nowhere points at the block. A finger is never quite still, and with the hours
    /// pinched small two points are most of a quarter hour.
    func testAHoldThatGoesNowherePicksTheBlockOut() throws {
        let b = block(9 * 60, 10 * 60)
        var hold = try XCTUnwrap(BlockHold(b, grab: .move, at: 240, hourHeight: 26))
        XCTAssertEqual(hold.release(among: [b]), .select)
        hold.move(to: 244, hourHeight: 26)
        XCTAssertFalse(hold.moved)
        XCTAssertEqual(hold.drag.startMinute, 9 * 60, "a tremor moved the block")
        XCTAssertEqual(hold.release(among: [b]), .select)
        // Away and back again is a changed mind: nothing is written.
        hold.move(to: 300, hourHeight: 26)
        hold.move(to: 241, hourHeight: 26)
        XCTAssertTrue(hold.moved)
        XCTAssertEqual(hold.release(among: [b]), .select)
    }

    /// A sync that moved the block, or took it away, while it was held: the finger was on something
    /// that is no longer there, and writing its answer would undo what came in.
    func testABlockThatChangedUnderTheFingerIsNotWritten() throws {
        let b = block(9 * 60, 10 * 60)
        var hold = try XCTUnwrap(BlockHold(b, grab: .bottom, at: 600, hourHeight: 60))
        hold.move(to: 660, hourHeight: 60)
        XCTAssertEqual(hold.release(among: [b]), .write(BlockDrag(nodeId: "x", startMinute: 540, endMinute: 660, grab: .bottom)))
        XCTAssertEqual(hold.release(among: [block(13 * 60, 14 * 60)]), .nothing)
        XCTAssertEqual(hold.release(among: [block(9 * 60, 10 * 60, id: "other")]), .nothing)
        // Another block arriving beside it only makes it narrower.
        XCTAssertNotEqual(hold.release(among: [block(9 * 60, 10 * 60, 1, 2)]), .nothing)
    }

    /// A pinch while a block is held changes how tall the hours are, not where the finger is in the day.
    func testTheHoursMayChangeHeightUnderAHeldBlock() throws {
        var hold = try XCTUnwrap(BlockHold(block(9 * 60, 10 * 60), grab: .move, at: 570, hourHeight: 60))
        hold.move(to: 1260, hourHeight: 120)   // 10:30 on hours twice as tall
        XCTAssertEqual(hold.drag.startMinute, 10 * 60)
    }

    func testSomebodyElsesMeetingCannotBeHeldOrNudged() {
        let theirs = TimedBlock(item: .device(device("device:1", LocalDateTime(date: day, hour: 9), LocalDateTime(date: day, hour: 10))),
                                startMinute: 540, endMinute: 600, column: 0, columns: 1)
        XCTAssertFalse(TimelineLayout.canMove(theirs.item))
        XCTAssertNil(BlockHold(theirs, grab: .move, at: 560, hourHeight: 60))
        XCTAssertNil(BlockHold.nudged(theirs, .move, by: 15))
        XCTAssertTrue(TimelineLayout.canMove(block(0, 30).item))
    }

    // MARK: what VoiceOver's actions do

    func testANudgeIsAQuarterHourFromTheNextQuarter() {
        func nudge(_ from: Int, _ to: Int, _ grab: BlockGrab, _ by: Int) -> [Int]? {
            BlockHold.nudged(block(from, to), grab, by: by).map { [$0.startMinute, $0.endMinute] }
        }
        XCTAssertEqual(nudge(540, 600, .move, 15), [555, 615])
        XCTAssertEqual(nudge(540, 600, .move, -15), [525, 585])
        XCTAssertEqual(nudge(540, 600, .top, 15), [555, 600])
        XCTAssertEqual(nudge(540, 600, .bottom, -15), [540, 585])
        // Already as far, or as short, as it goes: nothing to do, and nothing to write.
        XCTAssertNil(nudge(0, 60, .move, -15))
        XCTAssertNil(nudge(1380, 1440, .bottom, 15))
        XCTAssertNil(nudge(540, 560, .bottom, -15))
    }

    // MARK: where the finger is

    func testTheEndsOfABlockAreHandlesAndItsMiddleNeverIs() {
        XCTAssertEqual(TimelineLayout.grab(at: 0, height: 120), .top)
        XCTAssertEqual(TimelineLayout.grab(at: 18, height: 120), .top)
        XCTAssertEqual(TimelineLayout.grab(at: 19, height: 120), .move)
        XCTAssertEqual(TimelineLayout.grab(at: 102, height: 120), .bottom)
        // A short block: a third each, so there is always a middle.
        XCTAssertEqual(TimelineLayout.grab(at: 15, height: 30), .move)
        XCTAssertEqual(TimelineLayout.grab(at: 9, height: 30), .top)
        XCTAssertEqual(TimelineLayout.grab(at: 21, height: 30), .bottom)
    }

    func testABlockIsFoundWhereItIsDrawn() {
        let blocks = [block(0, 1440, 0, 2, id: "all"), block(540, 570, 1, 2, id: "standup")]
        func at(_ x: Double, _ y: Double) -> String? {
            TimelineLayout.block(atX: x, y: y, in: blocks, laneWidth: 306, hourHeight: 60)?.item.nodeId
        }
        XCTAssertEqual(at(100, 555), "all")
        XCTAssertEqual(at(200, 555), "standup")
        XCTAssertNil(at(200, 400), "the bare hours beside it")
        XCTAssertNil(at(200, 569.5), "the gap under a block is not the block")
        let f = TimelineLayout.frame(start: 540, end: 570, column: 1, columns: 2, laneWidth: 306, hourHeight: 60)
        XCTAssertEqual(f, BlockFrame(x: 153, y: 540, width: 147, height: 28))
        // Too short to draw at this height: as tall as a block gets when it is small, and as easy to hit.
        XCTAssertEqual(TimelineLayout.frame(start: 540, end: 560, column: 0, columns: 1, laneWidth: 306, hourHeight: 26).height, 16)
    }

    func testAHeldBlockSaysItsTimes() {
        XCTAssertEqual(BlockDrag(nodeId: "x", startMinute: 545, endMinute: 630, grab: .move).words, "9:05–10:30")
        XCTAssertEqual(BlockDrag(nodeId: "x", startMinute: 1380, endMinute: 1440, grab: .move).words, "23:00–0:00")
    }

    // MARK: marking a range

    /// The press takes the nearest quarter and holds fifteen minutes at once; the far end then follows.
    func testARangeStartsAQuarterLongAndFollowsTheFinger() {
        var mark = RangeMark(at: 608, hourHeight: 60)
        XCTAssertEqual([mark.start, mark.end], [615, 630])
        XCTAssertEqual(mark.words, "10:15–10:30")
        mark.move(to: 608 + 60, hourHeight: 60)
        XCTAssertEqual([mark.start, mark.end], [615, 690])
        mark.move(to: 608 + 65, hourHeight: 60)
        XCTAssertEqual([mark.start, mark.end], [615, 695], "it follows by the minute")
        XCTAssertEqual([mark.landed.start, mark.landed.end], [615, 690], "and lands on the quarter")
        mark.move(to: 5_000, hourHeight: 60)
        XCTAssertEqual([mark.landed.start, mark.landed.end], [615, 1440])
    }

    /// Upward works too, as it has on the iPhone; Android stops at the quarter it started with.
    func testARangeMayBePulledUpward() {
        var mark = RangeMark(at: 600, hourHeight: 60)
        mark.move(to: 597, hourHeight: 60)
        XCTAssertEqual([mark.start, mark.end], [600, 615], "a tremor is not a direction")
        mark.move(to: 480, hourHeight: 60)
        XCTAssertEqual([mark.landed.start, mark.landed.end], [480, 600])
        mark.move(to: -400, hourHeight: 60)
        XCTAssertEqual([mark.landed.start, mark.landed.end], [0, 600])
    }

    /// The last quarter of the day is a range too. (Android's clamp there is an error, and it stops.)
    func testARangeAtTheVeryEndOfTheDay() {
        let mark = RangeMark(at: 1439, hourHeight: 60)
        XCTAssertEqual([mark.landed.start, mark.landed.end], [1425, 1440])
    }
}

/// The tray's first chip and what is under it — read from the `LazyColumn` in `TaskRail.kt`.
final class RailTrayTests: XCTestCase {
    private let today = LocalDate("2026-12-30")!
    private func task(_ id: String, due: LocalDate?) -> Node {
        Node(id: id, workspaceId: "", parentId: nil, type: NodeType.task, title: id, rank: "a", done: false, inProgress: false,
             indent: 0, systemKey: nil, createdAt: 0, due: due.map { DueSpec(.allDay($0)) })
    }
    private func runs(_ shelf: RailBucket, _ tasks: [Node], _ day: LocalDate) -> [String] {
        let shelves = railShelves(tasks, today: today, planning: day)
        return RailTray.runs(shelf, shelves, day: day, today: today, locale: Locale(identifier: "en_US_POSIX"))
            .map { "\($0.heading ?? "-")|\($0.empty ?? "-")|\($0.tasks.map(\.id).joined(separator: ","))" }
    }

    func testAnotherDaysTasksComeFirstAndTodaysAreStillUnderThem() {
        let tomorrow = today.adding(days: 1)
        let both = [task("a", due: today), task("b", due: tomorrow)]
        XCTAssertEqual(runs(.today, both, tomorrow), ["-|-|b", "Still today|-|a"])
        XCTAssertEqual(runs(.today, [both[0]], tomorrow), ["-|Nothing due tomorrow.|", "Still today|-|a"])
        XCTAssertEqual(runs(.today, [both[1]], tomorrow), ["-|-|b"])
        XCTAssertEqual(runs(.today, [], tomorrow), ["-|Nothing due tomorrow.|"])
        XCTAssertEqual(runs(.today, both, today), ["-|-|a"])
        XCTAssertEqual(runs(.today, [], today), ["-|Nothing due today.|"])
        XCTAssertEqual(runs(.undated, both, tomorrow), ["-|Everything has a date.|"])
        // The day's own shelf is never a chip of its own: asked for, it is the first one.
        XCTAssertEqual(runs(.day, both, tomorrow), runs(.today, both, tomorrow))
    }

    func testTheShelfForAnotherDayIsOnlyThereForAnotherDay() {
        XCTAssertNil(railShelves([], today: today, planning: today)[.day])
        XCTAssertNil(railShelves([], today: today)[.day])
        XCTAssertEqual(railShelves([], today: today, planning: today.adding(days: 2)).count, 5)
    }
}

/// Writing a block's new hours, and what it must leave alone.
final class SetSpanTests: XCTestCase {
    private let nine = LocalDateTime("2027-01-04T09:00")!
    private func workspace(_ lines: [String]) throws -> (WorkspaceStore, WorkspaceWriter) {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("span-\(UUID())")
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let store = WorkspaceStore(root: dir, id: "")
        store.scaffold(name: "Span", now: 1)
        store.writePage(PageDoc(id: "list", type: NodeType.list, parent: nil, title: "List",
                                modifiedAt: Date(timeIntervalSince1970: 0), device: nil, blocks: lines.map(PageCodec.decodeBlock)))
        return (store, WorkspaceWriter(store: store, device: nil))
    }
    private func lines(_ store: WorkspaceStore) -> [String] { store.readPage("list")?.blocks.map(PageCodec.encodeBlock) ?? [] }

    /// The id, the words and every other token stay.
    func testOnlyTheHoursOfTheLineChange() throws {
        let (store, w) = try workspace(["@ 2027-01-04T14:00/PT1H Review ^e rrule:FREQ=WEEKLY loc:Room%203 col:Teal remind:10", "- [ ] other ^t"])
        let before = lines(store)[0]
        try w.setSpan("e", from: nine, to: nine.adding(seconds: 5400))
        let after = lines(store)
        XCTAssertEqual(after.count, 2)
        XCTAssertEqual(after[0], before.replacingOccurrences(of: "2027-01-04T14:00/PT1H", with: "2027-01-04T09:00/PT1H30M"))
        XCTAssertEqual(after[1], "- [ ] other ^t")
    }

    /// One change, and the kind that is synced at once: the block was put somewhere.
    func testItIsOneStructuralWrite() throws {
        let (_, w) = try workspace(["@ 2027-01-04T14:00/PT1H Review ^e"])
        var changes: [WorkspaceWriter.Change] = []
        w.onChange = { changes.append($0) }
        try w.setSpan("e", from: nine, to: nine.adding(seconds: 3600))
        XCTAssertEqual(changes, [.structural])
        try w.setSpan("e", from: nine, to: nine.adding(seconds: 3600))
        XCTAssertEqual(changes.count, 1, "the same hours again are not a change")
    }

    /// A block deleted by a sync while it was held, somebody else's meeting, a task with no time: the
    /// first two are refused out loud and nothing is written for any.
    func testWhatIsNotThereIsRefusedAndNothingIsWritten() throws {
        let (store, w) = try workspace(["- [ ] no time ^t", "@ 2027-01-04T14:00/PT1H Review ^e"])
        let before = lines(store)
        XCTAssertThrowsError(try w.setSpan("gone", from: nine, to: nine.adding(seconds: 3600)))
        XCTAssertThrowsError(try w.setSpan("device:42", from: nine, to: nine.adding(seconds: 3600)))
        XCTAssertNoThrow(try w.setSpan("t", from: nine, to: nine.adding(seconds: 3600)))
        XCTAssertEqual(lines(store), before)
    }

    /// A task that has gone from the page still gets its time, at the end, rather than being lost.
    func testASittingForATaskNotOnThePageGoesAtTheEnd() throws {
        let (store, w) = try workspace(["- [ ] a ^a", "- [ ] b ^b"])
        let id = try w.addSitting(for: "elsewhere", on: "list", from: nine, to: nine.adding(seconds: 900))
        XCTAssertEqual(lines(store).last, "@ 2027-01-04T09:00/PT15M ^\(id) for:elsewhere remind:0")
    }
}
