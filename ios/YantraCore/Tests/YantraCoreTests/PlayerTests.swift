import XCTest
@testable import YantraCore

/// The player carries only your tasks, and reads the same number as the focus screen. Expectations
/// are from `isMineToPlay` (domain/RunningTask.kt:333-334), `Now.started` and `Now.readingSecs`
/// (RunningTask.kt:73-92, 172-196), the player's `mine` (App.kt:443-449), `inProgress()`
/// (data/db/Daos.kt:305-309), and Android's `InProgressIsPerPersonTest` and `RunningStackTest`.
final class PlayerTests: XCTestCase {

    private var dirs: [URL] = []
    override func tearDown() { dirs.forEach { try? FileManager.default.removeItem(at: $0) } }

    func testYourPlayerHasWhatYouAreOnAndWhatNobodyClaimed() {
        XCTAssertTrue(RunningStack.isMine(startedBy: [], me: "batunii"))
        XCTAssertTrue(RunningStack.isMine(startedBy: ["sai", "Batunii"], me: "batunii"))
        XCTAssertFalse(RunningStack.isMine(startedBy: ["sai"], me: "batunii"))
        // Signed in as nobody, only an unclaimed task can be yours.
        XCTAssertFalse(RunningStack.isMine(startedBy: ["sai"], me: nil))
        XCTAssertTrue(RunningStack.isMine(startedBy: [], me: nil))
    }

    private func page(_ id: String, at: String, _ lines: [String]) -> String {
        "---\nid: \(id)\ntype: list\ntitle: \(id)\nmodified_at: \(at)\n---\n" + lines.map { $0 + "\n" }.joined()
    }

    private func index(_ pages: [String: String]) throws -> WorkspaceIndex {
        let dir = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("player-\(UUID())")
        dirs.append(dir)
        let store = WorkspaceStore(root: dir, id: "w1")
        store.scaffold(name: "T", now: 0)
        for (id, text) in pages { store.writePage(try XCTUnwrap(PageCodec.decode(text), id)) }
        return WorkspaceIndex.read(store)
    }

    func testOnlyYoursAndNobodysAreStarted() throws {
        let ix = try index(["a": page("a", at: "2026-12-01T10:00:00Z", [
            "- [~] mine ^m on:sai on:batunii",
            "- [~] theirs ^t on:ann",
            "- [~] nobody's ^n",
            "- [ ] open ^o",
            "- [x] done ^d",
        ])])
        XCTAssertEqual(RunningStack.started(in: ix, me: "Sai").map(\.0), ["m", "n"])
        XCTAssertEqual(RunningStack.started(in: ix, me: "ann").map(\.0), ["t", "n"])
        XCTAssertEqual(RunningStack.started(in: ix, me: nil).map(\.0), ["n"])
    }

    /// `ORDER BY updated_at DESC`, and a line's `updated_at` is its page's `modified_at`
    /// (data/workspace/PageMapper.kt:90, 127-128).
    func testTheNewestPageComesFirstAndATitleIsPlain() throws {
        let ix = try index([
            "a": page("a", at: "2026-12-01T10:00:00Z", ["- [~] older ^a1"]),
            "b": page("b", at: "2026-12-03T10:00:00Z", ["- [~] read \(Links.encode(label: "the memo", targetId: "x")) ^b1", "- [~] second ^b2"]),
        ])
        let started = RunningStack.started(in: ix, me: nil)
        XCTAssertEqual(started.map(\.0), ["b1", "b2", "a1"])
        XCTAssertEqual(started.map(\.1), ["read the memo", "second", "older"])
    }

    /// A card that is only there because its time has come is not a started task.
    func testASittingAloneIsNotStarted() {
        let cards = RunningStack.stack(
            started: [("a", "A")],
            sittings: [SittingSpan(taskId: "s", title: "S", startUtc: 1_000, endUtc: 3_000),
                       SittingSpan(taskId: "a", title: "A", startUtc: 1_000, endUtc: 3_000)],
            at: 2_000)
        XCTAssertEqual(cards.map(\.nodeId), ["a", "s"])
        XCTAssertEqual(cards.map(\.started), [true, false])
    }

    /// Forty minutes, twelve in: 28:00 on the bar, as on the screen it opens.
    func testACommittedSessionCountsDownAndAnOpenOneUp() {
        XCTAssertEqual(RunningStack.readingSecs(plannedSecs: 40 * 60, elapsedSecs: 12 * 60), 28 * 60)
        XCTAssertEqual(RunningStack.readingSecs(plannedSecs: 0, elapsedSecs: 12 * 60), 12 * 60)
        XCTAssertEqual(RunningStack.readingSecs(plannedSecs: 60, elapsedSecs: 90), 0)
        let cards = RunningStack.stack(started: [("t", "t")], timing: ("t", 28 * 60), at: 2_000)
        XCTAssertEqual(cards.first?.readingSecs, 28 * 60)
    }
}
