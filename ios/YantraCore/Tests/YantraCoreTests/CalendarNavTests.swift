import XCTest
@testable import YantraCore

/// The calendar's paging — `CalendarViewModel.step`, `show` and `select` — and what it says about
/// today. Pure, so the month ends and the selection rules are checked without a screen.
final class CalendarNavTests: XCTestCase {

    func d(_ s: String) -> LocalDate { LocalDate(s)! }

    func nav(_ mode: CalendarSpan, _ selected: String, across: Int = 3) -> CalendarNav {
        CalendarNav(mode: mode, month: d(selected), selected: d(selected), daysAcross: across)
    }

    // MARK: step

    func testAMonthStepKeepsTheSameDayOfTheMonth() {
        var n = nav(.month, "2026-12-14")
        n.step(1)
        XCTAssertEqual(n.month, d("2027-01-01"))
        XCTAssertEqual(n.selected, d("2027-01-14"), "the day list must describe a day on screen")
        n.step(-1); n.step(-1)
        XCTAssertEqual(n.month, d("2026-11-01"))
        XCTAssertEqual(n.selected, d("2026-11-14"))
    }

    /// The 31st does not vanish on the way into a shorter month: it becomes that month's last day.
    func testAMonthStepFromThe31stLandsOnTheLastDay() {
        var n = nav(.month, "2027-01-31")
        n.step(1)
        XCTAssertEqual(n.selected, d("2027-02-28"))
        var leap = nav(.month, "2028-01-31")
        leap.step(1)
        XCTAssertEqual(leap.selected, d("2028-02-29"))
        var back = nav(.month, "2026-12-31")
        back.step(-1)
        XCTAssertEqual(back.selected, d("2026-11-30"))
    }

    func testAMonthStepCrossesTheYear() {
        var n = nav(.month, "2026-01-10")
        n.step(-1)
        XCTAssertEqual(n.month, d("2025-12-01"))
        XCTAssertEqual(CalendarNav.monthAdding(d("2026-12-01"), 13), d("2028-01-01"))
        XCTAssertEqual(CalendarNav.monthAdding(d("2026-01-01"), -25), d("2023-12-01"))
    }

    func testAWeekStepMovesOneScreenful() {
        var three = nav(.week, "2026-12-30", across: 3)
        three.step(1)
        XCTAssertEqual(three.selected, d("2027-01-02"))
        XCTAssertEqual(three.month, d("2027-01-01"), "the month follows the chosen day, as Android's select does")
        var seven = nav(.week, "2026-12-30", across: 7)
        seven.step(-1)
        XCTAssertEqual(seven.selected, d("2026-12-23"))
    }

    func testADayStepMovesOneDayAndTheMonthFollows() {
        var n = nav(.day, "2026-12-31")
        n.step(1)
        XCTAssertEqual(n.selected, d("2027-01-01"))
        XCTAssertEqual(n.month, d("2027-01-01"))
        n.step(0)
        XCTAssertEqual(n.selected, d("2027-01-01"), "no direction, no step")
    }

    func testSelectingADayInTheSameMonthLeavesTheMonth() {
        var n = nav(.month, "2026-12-14")
        n.select(d("2026-12-01"))
        XCTAssertEqual(n.month, d("2026-12-01"))
        n.select(d("2026-11-30"))
        XCTAssertEqual(n.month, d("2026-11-01"))
    }

    // MARK: window

    func testTheMonthWindowIsItsSixWeekGrid() {
        let w = nav(.month, "2026-12-14").window
        XCTAssertEqual(w.from, d("2026-11-30"), "the Monday on or before the 1st")
        XCTAssertEqual(w.toExclusive, d("2027-01-11"), "42 days on")
    }

    func testTheWeekAndDayWindows() {
        let three = nav(.week, "2026-12-30", across: 3).window
        XCTAssertEqual(three.from, d("2026-12-30"))
        XCTAssertEqual(three.toExclusive, d("2027-01-02"))
        let seven = nav(.week, "2026-12-30", across: 7).window
        XCTAssertEqual(seven.from, d("2026-12-28"), "seven snaps to the Monday")
        XCTAssertEqual(seven.toExclusive, d("2027-01-04"))
        let day = nav(.day, "2026-12-31").window
        XCTAssertEqual(day.from, d("2026-12-31"))
        XCTAssertEqual(day.toExclusive, d("2027-01-01"))
    }

    // MARK: showsToday

    func testShowsToday() {
        let today = d("2026-12-29")
        XCTAssertTrue(nav(.month, "2026-12-01").showsToday(today))
        XCTAssertFalse(nav(.month, "2027-01-05").showsToday(today))
        XCTAssertTrue(nav(.day, "2026-12-29").showsToday(today))
        XCTAssertFalse(nav(.day, "2026-12-30").showsToday(today))
        XCTAssertTrue(nav(.week, "2026-12-27", across: 3).showsToday(today))
        XCTAssertFalse(nav(.week, "2026-12-30", across: 3).showsToday(today))
        XCTAssertTrue(nav(.week, "2027-01-03", across: 7).showsToday(today), "the Monday-snapped week holds it")
    }
}

/// The focus setup's custom minutes — `FocusScreen.kt`: digits in any script, three at most.
final class FocusMinutesTests: XCTestCase {

    func testLatinDigits() {
        XCTAssertEqual(FocusMinutes.parse("90"), 90)
        XCTAssertEqual(FocusMinutes.parse(" 5 "), 5)
        XCTAssertNil(FocusMinutes.parse(""))
        XCTAssertNil(FocusMinutes.parse("0"))
        XCTAssertNil(FocusMinutes.parse("abc"))
    }

    /// An Arabic-Indic or Devanagari keyboard types its own digits; `Int(_:)` refused them.
    func testDigitsInOtherScripts() {
        XCTAssertEqual(FocusMinutes.parse("٤٥"), 45)
        XCTAssertEqual(FocusMinutes.parse("९०"), 90)
    }

    func testOnlyThreeDigitsAreKept() {
        XCTAssertEqual(FocusMinutes.clean("12345"), "123")
        XCTAssertEqual(FocusMinutes.parse("12345"), 123)
        XCTAssertEqual(FocusMinutes.clean("1a2b"), "12")
    }

    func testThingsThatLookLikeNumbersAreNotDigits() {
        XCTAssertEqual(FocusMinutes.clean("²Ⅻ½"), "")
        XCTAssertNil(FocusMinutes.parse("²"))
    }
}
