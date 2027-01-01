import XCTest
@testable import YantraCore

/// W4: what the always-on focus view draws, and how it gives the screen back.
final class AmbientFrameTests: XCTestCase {
    private struct Case: Decodable {
        let planned: Int, remaining: Int, elapsed: Int, running: Bool, finished: Bool
        let numeral: String?, unit: String?, caption: String?, progress: Double?, minute: Int?
    }

    private func frame(_ planned: Int, _ remaining: Int, _ elapsed: Int, running: Bool = true, finished: Bool = false) -> AmbientFrame? {
        AmbientFrame(nodeId: "t", title: "Write", plannedSecs: planned, remainingSecs: remaining, elapsedSecs: elapsed, isRunning: running, isFinished: finished)
    }

    /// Android's own `ambientFrame` over 400 random clocks.
    func testAsAndroidDrawsIt() throws {
        let file = ConformanceTests.root.appendingPathComponent("stats/ambient-random.json")
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: file))
        XCTAssertEqual(cases.count, 400)
        for c in cases {
            let got = frame(c.planned, c.remaining, c.elapsed, running: c.running, finished: c.finished)
            XCTAssertEqual(got?.numeral, c.numeral); XCTAssertEqual(got?.unit, c.unit)
            XCTAssertEqual(got?.caption, c.caption); XCTAssertEqual(got?.minute, c.minute)
            XCTAssertEqual(got?.progress ?? -1, c.progress ?? -1, accuracy: 1e-6)
        }
    }

    func testSixtySecondsAreOneFrame() {
        let minute = (0..<60).map { frame(1500, 1500 - 60 - $0, 60 + $0) }
        XCTAssertEqual(Set(minute.map { $0?.minute }), [1])
        XCTAssertEqual(Set(minute.map { $0?.progress }).count, 1)
        XCTAssertEqual(frame(1500, 1, 1499)?.numeral, "1", "never 0 with time left")
        XCTAssertNil(frame(1500, 0, 1500, finished: true))
    }

    func testTheShiftStaysInItsBoxAndDoesNotPark() {
        var random = SystemRandomNumberGenerator()
        var at = BurnIn.Shift()
        for _ in 0..<2000 {
            let next = BurnIn.step(from: at, using: &random)
            XCTAssertLessThanOrEqual(max(abs(next.x), abs(next.y)), BurnIn.bound)
            XCTAssertLessThanOrEqual(max(abs(next.x - at.x), abs(next.y - at.y)), BurnIn.step)
            at = next
        }
        XCTAssertEqual(BurnIn.axis(8, 1), 6)
        XCTAssertEqual(BurnIn.axis(-8, -1), -6)
        XCTAssertEqual(BurnIn.axis(8, 0), 8)
    }

    /// Left, and then taken away: the phone hears of it twice and the person's brightness comes back once.
    func testTheScreenIsGivenBackAsItWas() {
        var hold = ScreenHold()
        XCTAssertNil(hold.release(), "nothing was taken")
        XCTAssertEqual(hold.take(brightness: 0.8), 0.3)
        XCTAssertNil(hold.take(brightness: 0.3), "the dimmed value is not the person's own")
        XCTAssertTrue(hold.isHeld)
        XCTAssertEqual(hold.release(), 0.8)
        XCTAssertFalse(hold.isHeld)
        XCTAssertNil(hold.release())
        XCTAssertEqual(hold.take(brightness: 0.1), 0.1, "a darker screen is not made brighter")
        XCTAssertEqual(hold.release(), 0.1)
    }
}
