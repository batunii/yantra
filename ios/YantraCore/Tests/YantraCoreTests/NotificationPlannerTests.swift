import XCTest
@testable import YantraCore

/// The notifications are Android's: which ones, when, and what they say.
///
/// `conformance/notify/random.json` is Android's own answer (`tools/Notify.kt`):
/// `NotificationPlanner.kt` and the words of `ReminderReceiver.kt` over random pages. A bigger run:
///
///     bash conformance/tools/oracle.sh notify /tmp/notify.json 5000
///     YANTRA_NOTIFY=/tmp/notify.json swift test --filter NotificationPlannerTests
final class NotificationPlannerTests: XCTestCase {

    private struct Said: Decodable, Equatable {
        var key: String; var at: Int64; var title: String; var body: String; var actions: String
        var tag: String; var opens: String?; var focus: String?; var lines: [String]
    }
    private struct Case: Decodable {
        var zone: String; var now: Int64; var summary: Bool; var summaryAt: Int; var startingNow: Bool; var deadlines: Bool; var is24: Bool
        var pages: [String]; var alarms: [String]; var notices: [Said]
    }

    func testWhatWouldBeSaidIsWhatAndroidSays() throws {
        let file = ProcessInfo.processInfo.environment["YANTRA_NOTIFY"].map(URL.init(fileURLWithPath:))
            ?? ConformanceTests.root.appendingPathComponent("notify/random.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        let us = Locale(identifier: "en_US_POSIX")
        let scratch = FileManager.default.temporaryDirectory.appendingPathComponent("notify-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: scratch) }
        var wrong: [String] = []
        for (n, c) in cases.enumerated() {
            let dir = scratch.appendingPathComponent("\(n)")
            try FileManager.default.createDirectory(at: dir.appendingPathComponent("pages"), withIntermediateDirectories: true)
            for (i, text) in c.pages.enumerated() { try Data(text.utf8).write(to: dir.appendingPathComponent("pages/p\(i).md")) }
            let zone = TimeZone(identifier: c.zone)!
            // All-day values are midnights in the device's zone.
            let ix = WorkspaceIndex.read(WorkspaceStore(root: dir))
            let settings = NotifySettings(summary: c.summary, summaryAt: c.summaryAt, startingNow: c.startingNow, deadlines: c.deadlines)
            let alarms = NotificationPlanner.alarms(ix, settings: settings, now: c.now, zone: zone).map { "\($0.key) \($0.atMillis)" }
            let said = NotificationPlanner.upcoming(ix, settings: settings, now: c.now, zone: zone, is24: c.is24, locale: us, limit: .max).map {
                Said(key: $0.key, at: $0.at, title: $0.title, body: $0.body, actions: $0.actions.map(\.label).joined(separator: ","),
                     tag: $0.tag, opens: $0.opens, focus: $0.focus, lines: $0.lines)
            }
            if alarms != c.alarms {
                wrong.append("case \(n) alarms: only ours \(Set(alarms).subtracting(c.alarms).prefix(3)), only Android's \(Set(c.alarms).subtracting(alarms).prefix(3))")
            }
            if said != c.notices {
                let at = zip(said, c.notices).first { $0 != $1 }
                wrong.append("case \(n) said \(said.count) != \(c.notices.count): \(at.map { "\($0.0) != \($0.1)" } ?? "")")
            }
        }
        XCTAssertFalse(cases.isEmpty)
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) differ\n" + wrong.prefix(4).joined(separator: "\n"))
    }

    // MARK: - what the iOS app names them, and takes down

    private func utc() -> TimeZone { TimeZone(identifier: "UTC")! }

    private func index(_ lines: String) throws -> WorkspaceIndex {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("notify-ids-\(UUID().uuidString)")
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        try FileManager.default.createDirectory(at: dir.appendingPathComponent("pages"), withIntermediateDirectories: true)
        try Data("---\nid: p\ntype: list\ntitle: L\n---\n\(lines)\n".utf8).write(to: dir.appendingPathComponent("pages/p.md"))
        return WorkspaceIndex.read(WorkspaceStore(root: dir))
    }

    /// 2026-12-24 06:00 UTC.
    private let morning: Int64 = 1_798_092_000_000

    func testEveryNoticeHasItsOwnNameAndADeclaredSetOfButtons() throws {
        let ix = try index("""
        - [ ] Pay rent ^t1 due:2026-12-24T12:00:00Z+r60,10 deadline:2026-12-26
        @ 2026-12-24T14:00/PT30M Standup ^e1 remind:10
        """)
        let out = NotificationPlanner.upcoming(ix, settings: NotifySettings(), now: morning, zone: utc(), is24: true,
                                               locale: Locale(identifier: "en_US_POSIX"))
        let ids = out.map { NotificationPlanner.requestId($0, zone: utc()) }
        XCTAssertEqual(Set(ids).count, ids.count)
        XCTAssertTrue(ids.allSatisfy(NotificationPlanner.isPlanned))
        XCTAssertTrue(ids.contains("n:t1@60"))
        XCTAssertTrue(ids.contains("n:summary:today@0:2026-12-24"))
        XCTAssertTrue(out.allSatisfy { $0.actions.isEmpty || NotificationPlanner.actionSets.contains($0.actions) })
        XCTAssertEqual(NotificationPlanner.categoryId([.open, .snooze]), "yantra.open.snooze")
        XCTAssertEqual(NotificationPlanner.snoozeId(nodeId: "t1", offsetMin: 60), "snooze:t1:60")
        XCTAssertFalse(NotificationPlanner.isPlanned("focus-bell"))
    }

    func testWhatIsTakenDownIsWhatHasNothingLeftToSay() throws {
        let ix = try index("""
        - [ ] Open ^t1 due:2026-12-24T12:00:00Z+r60
        - [x] Finished ^t2 due:2026-12-24T12:00:00Z+r60
        """)
        func shown(_ id: String, _ node: String, _ tag: String? = nil) -> NotificationPlanner.Delivered {
            .init(id: id, nodeId: node, tag: tag ?? node)
        }
        let stale = NotificationPlanner.stale([
            shown("n:t1@60", "t1"),
            shown("n:t2@60", "t2"),
            shown("snooze:gone:10", "gone"),
            // A sitting whose task has been finished asks about nothing.
            shown("n:t1@0", "t1", "t2"),
            shown("n:summary:today@0:2026-12-24", NotificationPlanner.summaryNode, NotificationPlanner.summaryTag),
            shown("focus-bell", "gone"),
        ], ix, settings: NotifySettings(), now: morning, zone: utc())
        XCTAssertEqual(stale, ["n:t2@60", "snooze:gone:10", "n:t1@0"])
        // Turned off, a reminder already on screen goes with the ones still to come.
        XCTAssertEqual(NotificationPlanner.stale([shown("n:t1@60", "t1")], ix,
                                                 settings: NotifySettings(startingNow: false), now: morning, zone: utc()),
                       ["n:t1@60"])
    }

    func testDoneOnAnOldNotificationFinishesOnlyATaskStillOpen() throws {
        let ix = try index("""
        - [ ] Open ^t1
        - [x] Finished ^t2 done:2026-12-01
        """)
        XCTAssertTrue(NotificationPlanner.doneApplies(ix, tag: "t1"))
        XCTAssertFalse(NotificationPlanner.doneApplies(ix, tag: "t2"))
        XCTAssertFalse(NotificationPlanner.doneApplies(ix, tag: "gone"))
    }

    func testSavedSettingsFallBackAndStayInsideADay() {
        XCTAssertEqual(NotifySettings.stored(summary: nil, summaryAt: nil, startingNow: nil, deadlines: nil), NotifySettings())
        XCTAssertEqual(NotifySettings.stored(summary: false, summaryAt: 5000, startingNow: false, deadlines: false),
                       NotifySettings(summary: false, summaryAt: 1439, startingNow: false, deadlines: false))
        XCTAssertEqual(NotifySettings.stored(summary: nil, summaryAt: -3, startingNow: nil, deadlines: nil).summaryAt, 0)
    }
}
