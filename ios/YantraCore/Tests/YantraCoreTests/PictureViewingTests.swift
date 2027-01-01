import XCTest
@testable import YantraCore

/// `ui/components/PictureViewer.kt`: 2.5 times toward the finger, and back.
final class PictureZoomTests: XCTestCase {
    private let box = CGSize(width: 400, height: 800)

    func testADoubleTapZoomsTowardTheFinger() {
        let r = PictureZoom.doubleTapped(scale: 1, at: CGPoint(x: 100, y: 600), in: box)
        XCTAssertEqual(r.scale, 2.5)
        // The point under the finger is still under it: content point × scale − offset = finger.
        XCTAssertEqual(100 * 2.5 - r.offset.x, 100)
        XCTAssertEqual(600 * 2.5 - r.offset.y, 600)
        // Android's own sum, `(centre - at) * (s - 1)`, measured from the middle.
        XCTAssertEqual((box.width * 1.5) / 2 - r.offset.x, (200 - 100) * 1.5)
        XCTAssertEqual((box.height * 1.5) / 2 - r.offset.y, (400 - 600) * 1.5)
    }

    func testItNeverGoesPastThePicturesEdge() {
        let r = PictureZoom.doubleTapped(scale: 1, at: CGPoint(x: -5, y: 900), in: box)
        XCTAssertEqual(r.offset, CGPoint(x: 0, y: 800 * 1.5))
    }

    func testADoubleTapAtAnyZoomGoesBack() {
        for scale in [1.01, 2.5, 6] {
            let r = PictureZoom.doubleTapped(scale: scale, at: CGPoint(x: 10, y: 10), in: box)
            XCTAssertEqual(r.scale, 1)
            XCTAssertEqual(r.offset, .zero)
        }
        XCTAssertEqual(PictureZoom.spoken(2.5), "250 percent")
    }
}

/// "Paste" for a picture copied in the last two minutes (NodePageScreen.kt, `clipboardImageAt`).
final class CopiedPictureTests: XCTestCase {
    private let start = Date(timeIntervalSince1970: 1_800_000_000)
    private func at(_ s: TimeInterval) -> Date { start.addingTimeInterval(s) }

    func testAPictureIsOfferedForTwoMinutes() {
        var c = CopiedPicture()
        XCTAssertNil(c.timeLeft(at: start), "nothing seen yet")
        c.looked(count: 7, hasPicture: true, at: start)
        XCTAssertEqual(c.timeLeft(at: start), 120)
        // Looking again is not a new copy, so the two minutes do not start again.
        c.looked(count: 7, hasPicture: true, at: at(90))
        XCTAssertEqual(c.timeLeft(at: at(90)), 30)
        XCTAssertNil(c.timeLeft(at: at(120)))
        c.looked(count: 7, hasPicture: true, at: at(7200))
        XCTAssertNil(c.timeLeft(at: at(7200)), "the same picture was offered again hours later")
    }

    func testAnotherCopyReplacesIt() {
        var c = CopiedPicture()
        c.looked(count: 7, hasPicture: true, at: start)
        c.looked(count: 8, hasPicture: false, at: at(5))
        XCTAssertNil(c.timeLeft(at: at(5)), "words were copied over it")
        c.looked(count: 9, hasPicture: true, at: at(300))
        XCTAssertEqual(c.timeLeft(at: at(301)), 119)
    }

    func testARelaunchOrAClockSetBackDoesNotOfferItAfresh() throws {
        var c = CopiedPicture()
        c.looked(count: 7, hasPicture: true, at: start)
        var later = try JSONDecoder().decode(CopiedPicture.self, from: JSONEncoder().encode(c))
        later.looked(count: 7, hasPicture: true, at: at(600))
        XCTAssertNil(later.timeLeft(at: at(600)))
        XCTAssertNil(c.timeLeft(at: at(-3600)))
    }

    /// The clipboard's number starts again when the phone does, so a new copy can land on the one
    /// stored (fable-ios-port F9).
    func testACopyAfterARestartIsOfferedThoughItsNumberIsTheSame() {
        // Words had that number before.
        var words = CopiedPicture()
        words.looked(count: 7, hasPicture: false, at: start, uptime: 100)
        words.looked(count: 7, hasPicture: true, at: at(600), uptime: 700)
        XCTAssertEqual(words.timeLeft(at: at(600)), 120)
        // Another picture had it: the phone has been up for less time than it had been then.
        var picture = CopiedPicture()
        picture.looked(count: 7, hasPicture: true, at: start, uptime: 9000)
        picture.looked(count: 7, hasPicture: true, at: at(600), uptime: 40)
        XCTAssertEqual(picture.timeLeft(at: at(600)), 120)
        picture.looked(count: 7, hasPicture: true, at: at(900), uptime: 340)
        XCTAssertNil(picture.timeLeft(at: at(900)), "the same picture was offered twice")
        // And a picture's number that now belongs to words offers nothing.
        picture.looked(count: 7, hasPicture: false, at: at(910), uptime: 20)
        XCTAssertNil(picture.timeLeft(at: at(910)))
    }

    /// What an earlier version stored is still read: the same picture is not offered afresh.
    func testWhatWasStoredBeforeTheUptimeWasKeptIsRead() throws {
        var old = try JSONDecoder().decode(CopiedPicture.self, from: Data(#"{"count":7,"seenAt":0}"#.utf8))
        old.looked(count: 7, hasPicture: true, at: start, uptime: 50)
        XCTAssertNil(old.timeLeft(at: start))
    }
}
