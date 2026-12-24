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
}
