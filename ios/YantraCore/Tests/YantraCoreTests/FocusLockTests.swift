import XCTest
@testable import YantraCore

/// One clock across devices. `focus/lock.json` is the table the phone and the web agree on;
/// `focus/lock-random.json` is Android's own `FocusLock`, `isMine`, `readSessions` and the closing
/// rule of `endSession` over random logs (`conformance/tools/oracle.sh`). The rest follows Android's
/// `FocusLockTest`, and the wording is `RunningElsewhereHost`'s (ui/components/Running.kt:852-861).
final class FocusLockTests: XCTestCase {

    struct Fixture: Decodable {
        struct Collapse: Decodable { let name: String; let lines, expect: [String] }
        struct Lock: Decodable { let graceMs, openStaleMs: Int64; let cases: [Case] }
        struct Case: Decodable { let name: String; let plannedSecs: Int; let startedMs, now: Int64; let stale: Bool; let credit: Int }
        let collapse: [Collapse]; let lock: Lock
    }
    struct LockCase: Decodable { let log: String; let now: Int64; let here, elsewhere: String?; let minutes: Int?; let stopped: String? }

    private var roots: [URL] = []
    override func tearDown() { roots.forEach { try? FileManager.default.removeItem(at: $0) }; roots = [] }

    private func load<T: Decodable>(_ type: T.Type, _ name: String) throws -> T {
        try JSONDecoder().decode(type, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent(name)))
    }

    /// A shared workspace holding one task, `t1`.
    private func workspace(title: String = "Write") throws -> (WorkspaceStore, WorkspaceWriter) {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("yantra-lock-\(UUID().uuidString)")
        roots.append(root)
        let store = WorkspaceStore(root: root, id: "shared"); store.scaffold(name: "T", now: 0)
        let page = PageCodec.decode("---\nid: l\ntype: list\ntitle: L\n---\n- [ ] \(title) ^t1\n")
        store.writePage(try XCTUnwrap(page))
        let writer = WorkspaceWriter(store: store, device: "iphone16,2")
        writer.author = { "sai" }
        return (store, writer)
    }

    private func session(_ id: String, started: Int64 = 0, planned: Int = 0, by: String? = "me", ended: Int64? = nil,
                         device: String? = nil, node: String = "t1") -> FocusSession {
        FocusSession(id: id, nodeId: node, startedAt: started, endedAt: ended, plannedSecs: planned, by: by, device: device)
    }

    func testTheLogCollapsesAsTheTableSays() throws {
        for c in try load(Fixture.self, "focus/lock.json").collapse {
            XCTAssertEqual(FocusLog.collapseLines(c.lines), c.expect, c.name)
            // Order-free for the ends.
            XCTAssertEqual(Set(FocusLog.collapseLines(c.lines.reversed()).filter { FocusLog.endedAt($0) != nil }),
                           Set(c.expect.filter { FocusLog.endedAt($0) != nil }), c.name)
        }
    }

    func testTheLockGoesStaleAndCreditsByTheTable() throws {
        let lock = try load(Fixture.self, "focus/lock.json").lock
        XCTAssertEqual(FocusLock.graceMs, lock.graceMs)
        XCTAssertEqual(FocusLock.openStaleMs, lock.openStaleMs)
        XCTAssertEqual(lock.cases.count, 5)
        for c in lock.cases {
            let s = session("x", started: c.startedMs, planned: c.plannedSecs)
            XCTAssertEqual(FocusLock.isStale(s, now: c.now), c.stale, c.name)
            XCTAssertEqual(FocusLock.credit(s, now: c.now), c.credit, c.name)
        }
    }

    func testWhatLocksAndWhatDoesNot() {
        let mine: (FocusSession) -> Bool = { FocusLock.isMine($0, logins: ["ME"]) }
        let other = session("there", started: 1_000)
        XCTAssertEqual(FocusLock.elsewhere([other], hereId: nil, isMine: mine, now: 60_000), other)
        XCTAssertNil(FocusLock.elsewhere([session("here", started: 1_000)], hereId: "here", isMine: mine, now: 60_000))
        XCTAssertNil(FocusLock.elsewhere([session("t", started: 1_000, by: "someone")], hereId: nil, isMine: mine, now: 60_000))
        XCTAssertNil(FocusLock.elsewhere([session("old", planned: 1500), session("done", ended: 30_000)],
                                         hereId: nil, isMine: mine, now: 1_500_001))
        let newest = session("b", started: 5_000)
        XCTAssertEqual(FocusLock.elsewhere([session("a", started: 1_000), newest], hereId: nil, isMine: mine, now: 60_000), newest)
        // Nobody named is yours: Personal's, and every line written before sessions said whose.
        XCTAssertTrue(FocusLock.isMine(session("p", by: nil), logins: []))
        XCTAssertFalse(FocusLock.isMine(session("q", by: "sai"), logins: []))
    }

    /// A line no reader can use must not bring the app down.
    func testAnAbsurdStartDoesNotTrap() {
        let s = session("x", started: Int64.max - 5, planned: 1500)
        _ = FocusLock.isStale(s, now: 1)
        XCTAssertEqual(FocusLock.credit(s, now: 1), 0)
        _ = FocusLock.minutesIn(session("y", started: Int64.min), now: Int64.max)
    }

    func testRandomLogsAsAndroidReadsThem() throws {
        let cases = try load([LockCase].self, "focus/lock-random.json")
        XCTAssertEqual(cases.count, 300)
        var wrong: [String] = []
        for (i, c) in cases.enumerated() {
            let (store, writer) = try workspace()
            for line in c.log.split(separator: "\n", omittingEmptySubsequences: true) { store.appendFocus(String(line), month: "2023-11") }
            let other = FocusLock.runningElsewhere([store], index: WorkspaceIndex.read(store), hereId: c.here,
                                                   logins: ["sai", "Sai-Work"], now: c.now)
            if other?.line != c.elsewhere { wrong.append("\(i) elsewhere: \(other?.line ?? "nil") vs \(c.elsewhere ?? "nil")") }
            guard let s = other else { continue }
            if FocusLock.minutesIn(s, now: c.now) != c.minutes { wrong.append("\(i) minutes") }
            try writer.stopElsewhere(s, now: c.now)
            let after = FocusLedger.read(store).first { $0.id == s.id }?.line
            if after != c.stopped { wrong.append("\(i) stopped: \(after ?? "nil") vs \(c.stopped ?? "nil")") }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count): \(wrong.prefix(3))")
    }

    func testAStartIsRefusedWithAndroidsWords() throws {
        let (store, _) = try workspace(title: "Write [[the memo|x]]")
        store.appendFocus(session("there", started: 1_000, by: "Sai", device: "Pixel 8").line, month: "1970-01")
        let ix = WorkspaceIndex.read(store)
        let e = try XCTUnwrap(FocusLock.refusal(wantNodeId: "other", wantTitle: "Next", wantPlannedSecs: 1500, [store], index: ix,
                                                hereId: nil, logins: ["sai"], now: 1_000 + 25 * 60_000 + 30_000))
        XCTAssertEqual(e.session.id, "there")
        XCTAssertEqual(e.title, Links.plain("Write [[the memo|x]]"))
        XCTAssertEqual(e.minutes, 25)
        XCTAssertEqual([e.wantNodeId, e.wantTitle], ["other", "Next"])
        XCTAssertEqual(e.wantPlannedSecs, 1500)
        XCTAssertEqual(e.heading, "Running on Pixel 8")
        XCTAssertEqual(e.message, "“\(e.title)” · 25 min. Stopping it here ends that session now and starts this one — the time it has had still counts.")
        XCTAssertEqual([FocusLock.Elsewhere.confirm, FocusLock.Elsewhere.dismiss, FocusLock.stoppedNotice],
                       ["Stop it here", "Leave it running", "Stopped on another device"])

        var bare = e; bare.title = "  "; bare.session.device = nil
        XCTAssertEqual(bare.heading, "Running on another device")
        XCTAssertTrue(bare.message.hasPrefix("“Untitled” · 25 min."))

        // This device's own session, a teammate's, and nobody signed in: nothing is refused.
        XCTAssertNil(FocusLock.refusal(wantNodeId: "o", wantTitle: "", wantPlannedSecs: 0, [store], index: ix,
                                       hereId: "there", logins: ["sai"], now: 2_000))
        XCTAssertNil(FocusLock.refusal(wantNodeId: "o", wantTitle: "", wantPlannedSecs: 0, [store], index: ix,
                                       hereId: nil, logins: ["ann"], now: 2_000))
    }

    /// Any session started marks its task: Android watches the clock and calls `setInProgress`
    /// (App.kt:836-845), whichever screen or widget started it.
    func testStartingASessionWritesItsRowAndMarksTheTask() throws {
        let (store, writer) = try workspace()
        let row = try writer.startSession(id: "s", nodeId: "t1", startedAt: 1_000, plannedSecs: 1500, device: "Pixel 8")
        XCTAssertEqual(store.readFocusLines(), [row.line])
        // A row just opened reads `1` and `ran_out`: the entity's default (data/db/Entities.kt), as
        // Android's `FocusLockTest` shows.
        XCTAssertEqual(row.line, "s\tt1\t1000\t\t1500\t\t1\tran_out\tsai\tPixel 8")
        func taskLine() -> String? { store.readPage("l")?.blocks.first.map { PageCodec.encodeBlock($0) } }
        XCTAssertEqual(taskLine(), "- [~] Write ^t1 on:sai")
        // A finished task is not picked up again (Repos.kt:642), and a task that is gone still gets
        // its row.
        try writer.setDone("t1", true)
        _ = try writer.startSession(id: "s2", nodeId: "t1", startedAt: 2_000, plannedSecs: 0, device: nil)
        XCTAssertEqual(taskLine()?.hasPrefix("- [x] Write"), true)
        _ = try writer.startSession(id: "s3", nodeId: "gone", startedAt: 3_000, plannedSecs: 0, device: nil)
        XCTAssertEqual(store.readFocusLines().count, 3)
    }

    /// The reconciler drops a session naming a task the workspace does not have
    /// (data/workspace/WorkspaceReconciler.kt:275-279), so it locks nothing.
    func testASessionOfAGoneTaskLocksNothing() throws {
        let (store, _) = try workspace()
        store.appendFocus(session("there", started: 1_000, by: nil, node: "gone").line, month: "1970-01")
        XCTAssertNil(FocusLock.runningElsewhere([store], index: WorkspaceIndex.read(store), hereId: nil, logins: [], now: 2_000))
    }

    /// "Stop it here" writes the end as though it had been stopped where it runs: the device and login
    /// it started with stay, and its own device finds it closed.
    func testStoppingItHereClosesItAndItsDeviceFindsOut() throws {
        let (store, writer) = try workspace()
        let running = session("s", started: 1_000, planned: 1500, by: "sai", device: "Pixel 8")
        store.appendFocus(running.line, month: running.monthKey)
        XCTAssertFalse(FocusLock.closedElsewhere("s", [store]))
        try writer.stopElsewhere(running, now: 601_000)
        XCTAssertTrue(FocusLock.closedElsewhere("s", [store]))
        XCTAssertEqual(FocusLedger.read(store).first?.line, "s\tt1\t1000\t601000\t1500\t600\t0\tstopped\tsai\tPixel 8")
        // A session the log does not have is left alone (`dao.byId(sessionId) ?: return`).
        try writer.stopElsewhere(session("nope"), now: 1)
        XCTAssertEqual(store.readFocusLines().count, 2)
    }

    /// After a sync the rows are already read: an open row is not a closed one, and another
    /// session's end says nothing about this one.
    func testClosedElsewhereAnswersFromRowsAlreadyRead() {
        XCTAssertFalse(FocusLock.closedElsewhere("s", [FocusSession]()))
        XCTAssertFalse(FocusLock.closedElsewhere("s", [session("s"), session("other", ended: 5)]))
        XCTAssertTrue(FocusLock.closedElsewhere("s", [session("s"), session("s", ended: 5)]))
    }
}
