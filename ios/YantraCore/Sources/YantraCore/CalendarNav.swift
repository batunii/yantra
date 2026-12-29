import Foundation

/// Month, week or one day — `CalendarMode` in `CalendarViewModel.kt`.
public enum CalendarSpan: Sendable, CaseIterable { case month, week, day }

/// Where the calendar is looking, and how it moves — `CalendarViewModel.step`, `show`, `select` and
/// the screen's `showsToday`.
///
/// Pure, so the paging rules can be tested without a screen. The app's `CalendarModel` holds the
/// published copies of these four values and asks this what the next ones are.
public struct CalendarNav: Equatable, Sendable {
    public var mode: CalendarSpan
    /// The first of the month on screen.
    public var month: LocalDate
    public var selected: LocalDate
    /// How many days the week view draws: seven on a wide screen, three on a phone.
    public var daysAcross: Int

    public init(mode: CalendarSpan, month: LocalDate, selected: LocalDate, daysAcross: Int) {
        self.mode = mode
        self.month = LocalDate(year: month.year, month: month.month, day: 1)
        self.selected = selected
        self.daysAcross = max(1, daysAcross)
    }

    /// Steps by whatever the view is a view *of* — a month in Month, a screenful in Week, a day in
    /// Day. The arrows mean "next one of these", not "next month" regardless of what is on screen.
    public mutating func step(_ direction: Int) {
        let d = direction > 0 ? 1 : direction < 0 ? -1 : 0
        if d == 0 { return }
        switch mode {
        case .month: show(CalendarNav.monthAdding(month, d))
        case .week: select(selected.adding(days: d * daysAcross))
        case .day: select(selected.adding(days: d))
        }
    }

    /// Pages the month and keeps the chosen day inside it, or the day list under the grid describes
    /// a day nobody can see. Same day of the month where the month has one; its last day otherwise,
    /// which is what stops the 31st vanishing on the way into November.
    public mutating func show(_ first: LocalDate) {
        month = LocalDate(year: first.year, month: first.month, day: 1)
        if selected.year != month.year || selected.month != month.month {
            let last = LocalDate.daysIn(month: month.month, year: month.year)
            selected = LocalDate(year: month.year, month: month.month, day: min(selected.day, last))
        }
    }

    /// Chooses a day, and brings its month on screen if it is not already.
    public mutating func select(_ day: LocalDate) {
        selected = day
        if day.year != month.year || day.month != month.month {
            month = LocalDate(year: day.year, month: day.month, day: 1)
        }
    }

    /// The days on screen, as a half-open range — what the device read is asked for.
    public var window: (from: LocalDate, toExclusive: LocalDate) {
        switch mode {
        case .month:
            let g = monthGrid(month)
            return (g[0], g[g.count - 1].adding(days: 1))
        case .week:
            let s = TimelineLayout.span(selected, daysAcross)
            return (s[0], s[s.count - 1].adding(days: 1))
        case .day:
            return (selected, selected.adding(days: 1))
        }
    }

    /// Whether today is already on screen, which is the only thing that makes a Today key worth drawing.
    public func showsToday(_ today: LocalDate) -> Bool {
        switch mode {
        case .month: return today.year == month.year && today.month == month.month
        case .day: return today == selected
        case .week: return TimelineLayout.span(selected, daysAcross).contains(today)
        }
    }

    /// The first of the month `by` months from `first`'s.
    public static func monthAdding(_ first: LocalDate, _ by: Int) -> LocalDate {
        let zeroBased = first.year * 12 + (first.month - 1) + by
        let year = zeroBased >= 0 ? zeroBased / 12 : (zeroBased - 11) / 12
        return LocalDate(year: year, month: zeroBased - year * 12 + 1, day: 1)
    }
}
