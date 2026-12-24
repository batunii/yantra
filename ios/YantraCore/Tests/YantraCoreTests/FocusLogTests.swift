import XCTest
@testable import YantraCore

/// The focus log, against what Android's own `sessionLine`, `readSessions`, `FocusLog` and
/// `ConflictResolver` make of the same text (`conformance/tools/oracle.sh`).
final class FocusLogTests: XCTestCase {

    struct SessionCase: Decodable {
        let id, nodeId: String; let startedAt: Int64; let endedAt: Int64?; let plannedSecs: Int; let actualSecs: Int?
        let outcome: String; let by: String?; let device: String?; let line: String
    }
    struct LogCase: Decodable { let local: String; let remote: String; let merged: String; let read: [String] }
    struct MergeCase: Decodable { let name, path, local, remote, merged: String }

    private func load<T: Decodable>(_ type: T.Type, _ name: String) throws -> T {
        try JSONDecoder().decode(type, from: Data(contentsOf: ConformanceTests.root.appendingPathComponent(name)))
    }

    private var roots: [URL] = []
    override func tearDown() { roots.forEach { try? FileManager.default.removeItem(at: $0) }; roots = [] }

    private func workspace(author: String?) -> (WorkspaceStore, WorkspaceWriter) {
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("yantra-focus-\(UUID().uuidString)")
        roots.append(root)
        let store = WorkspaceStore(root: root, id: author == nil ? "" : "shared"); store.scaffold(name: "T", now: 0)
        let writer = WorkspaceWriter(store: store, device: "iphone16,2")
        writer.author = { author }
        return (store, writer)
    }

    /// Fields 9 (`by`) and 10 (device) are read and written back, trailing tabs trimmed.
    func testSessionLinesAreAndroids() throws {
        for c in try load([SessionCase].self, "focus/log.json") {
            let made = FocusSession(id: c.id, nodeId: c.nodeId, startedAt: c.startedAt, endedAt: c.endedAt, plannedSecs: c.plannedSecs,
                                    actualSecs: c.actualSecs, outcome: c.outcome, by: c.by, device: c.device)
            XCTAssertEqual(made.line, c.line, "written")
            guard let s = FocusSession.parse(c.line) else { XCTFail("unread: \(c.line)"); continue }
            // An empty outcome is read back from the boolean, as the reconciler reads it.
            if c.outcome.isEmpty { XCTAssertEqual(s.outcome, FocusOutcome.stopped); continue }
            XCTAssertEqual(s.line, c.line, "written back")
            XCTAssertEqual(s.by, (c.by?.isEmpty ?? true) ? nil : c.by, c.line)
        }
    }

    /// Both merges of `pages/merge.json` that are focus logs, and 200 random pairs.
    func testLogMergesAreAndroids() throws {
        var cases = try load([MergeCase].self, "pages/merge.json").filter { $0.path.hasSuffix(".log") }.map { ($0.name, $0.local, $0.remote, $0.merged) }
        XCTAssertEqual(cases.count, 2)
        cases += try load([LogCase].self, "focus/merge-random.json").enumerated().map { ("random \($0.offset)", $0.element.local, $0.element.remote, $0.element.merged) }
        var wrong: [String] = []
        for (name, local, remote, merged) in cases {
            let got = ConflictResolver.resolve(path: "focus/2026-12.log", local: Data(local.utf8), remote: Data(remote.utf8)).bytes
            if got != Data(merged.utf8) { wrong.append("\(name): want \(merged.debugDescription)\n    got \(String(decoding: got ?? Data(), as: UTF8.self).debugDescription)") }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) merges differ:\n" + wrong.prefix(5).joined(separator: "\n"))
    }

    /// One session per id, the earliest end winning, as the reconciler reads them.
    func testSessionsAreReadAsAndroidReadsThem() throws {
        var wrong: [String] = []
        let (store, _) = workspace(author: nil)
        for (i, c) in try load([LogCase].self, "focus/merge-random.json").enumerated() {
            let dir = store.root.appendingPathComponent("focus")
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try Data(c.local.utf8).write(to: dir.appendingPathComponent("2026-11.log"))
            try Data(c.remote.utf8).write(to: dir.appendingPathComponent("2026-12.log"))
            let got = FocusLedger.read(store).map(\.line)
            if got != c.read { wrong.append("\(i): \(c.local.debugDescription) + \(c.remote.debugDescription)\n    want \(c.read)\n    got  \(got)") }
        }
        XCTAssertTrue(wrong.isEmpty, "\(wrong.count) logs read differently:\n" + wrong.prefix(5).joined(separator: "\n"))
    }

    /// `FocusRepository.startSession` and `endSession` (`FocusRepository.kt:120-165`): a shared
    /// workspace's session says who and where, and the closing line keeps both.
    func testASessionSaysWhoTimedItAndWhere() throws {
        let (_, writer) = workspace(author: "sai")
        let open = writer.newSession(id: "s1", nodeId: "t1", startedAt: 1_000, plannedSecs: 1500, device: "iPhone")
        try writer.appendFocus(open.line, month: "2026-12")
        XCTAssertEqual(open.line, "s1\tt1\t1000\t\t1500\t\t1\tran_out\tsai\tiPhone")

        // What the app has at the end is only the clock: no `by`, no device.
        let clock = FocusSession(id: "s1", nodeId: "t1", startedAt: 1_000, plannedSecs: 1500)
        let row = writer.closingRow(clock, device: "another name")
        let closed = FocusLedger.settle(row, actualSecs: 90, outcome: FocusOutcome.stopped, now: 91_000)
        XCTAssertEqual(closed.line, "s1\tt1\t1000\t91000\t1500\t90\t0\tstopped\tsai\tiPhone")
    }

    /// Personal stamps no login (`Workspaces.authorOf`), and the line still names the device.
    func testAPersonalSessionNamesOnlyTheDevice() {
        let (_, writer) = workspace(author: nil)
        let s = writer.newSession(id: "s1", nodeId: "t1", startedAt: 1_000, plannedSecs: 0, device: " iPhone\t")
        XCTAssertEqual(s.line, "s1\tt1\t1000\t\t0\t\t1\tran_out\t\tiPhone")
    }

    /// A session Android started keeps its `by` and device when iOS closes it, and fields past the
    /// tenth, should a newer build add any, are not dropped.
    func testClosingAnAndroidSessionKeepsWhatItWrote() throws {
        let (_, writer) = workspace(author: "sai")
        try writer.appendFocus("s1\tt1\t1000\t\t0\t\t1\tran_out\tbatunii\tPixel 8\televenth", month: "2026-12")
        let row = writer.closingRow(FocusSession(id: "s1", nodeId: "t1", startedAt: 1_000, plannedSecs: 0), device: "iPhone")
        let closed = FocusLedger.settle(row, actualSecs: 90, outcome: FocusOutcome.stopped, now: 91_000)
        XCTAssertEqual(closed.line, "s1\tt1\t1000\t91000\t0\t90\t0\tstopped\tbatunii\tPixel 8\televenth")
    }
}
