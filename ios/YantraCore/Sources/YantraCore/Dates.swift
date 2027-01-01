import Foundation

/// The one way the app says a date — `ui/format/Dates.kt`. Day first, always; the year only when it
/// is not this one.
public enum Dates {
    /// "Today", "Tomorrow", "Yesterday", or nil for any other day.
    public static func relativeDay(_ day: LocalDate, _ today: LocalDate = .today()) -> String? {
        switch day.epochDay - today.epochDay {
        case 0: return "Today"
        case 1: return "Tomorrow"
        case -1: return "Yesterday"
        default: return nil
        }
    }

    /// "21 Dec", or "21 Dec 2027" when the year is not today's.
    public static func short(_ day: LocalDate, _ today: LocalDate = .today(), locale: Locale = .current) -> String {
        let base = "\(day.day) \(month(day, locale))"
        return day.year == today.year ? base : "\(base) \(day.year)"
    }

    /// A row's date: the relative word, or `short`.
    public static func label(_ day: LocalDate, _ today: LocalDate = .today(), locale: Locale = .current) -> String {
        relativeDay(day, today) ?? short(day, today, locale: locale)
    }

    /// "Mon 21 Dec".
    public static func withWeekday(_ day: LocalDate, locale: Locale = .current) -> String {
        "\(weekday(day, locale)) \(day.day) \(month(day, locale))"
    }

    /// "Monday 21 December" — a heading, and what VoiceOver says for a day.
    public static func long(_ day: LocalDate, locale: Locale = .current) -> String {
        "\(weekday(day, locale, full: true)) \(day.day) \(symbols(locale).monthSymbols[day.month - 1])"
    }

    /// The date beside a day's name. A day called Today has given up its weekday to be called that,
    /// so its date gives it back: "Sun 20 Dec".
    public static func besideName(_ day: LocalDate, _ today: LocalDate, locale: Locale = .current) -> String {
        let date = "\(day.day) \(month(day, locale))"
        return abs(day.epochDay - today.epochDay) <= 1 ? "\(weekday(day, locale)) \(date)" : date
    }

    /// What a day is called on the page: the relative word, or its weekday ("Friday").
    public static func dayName(_ day: LocalDate, _ today: LocalDate, locale: Locale = .current) -> String {
        relativeDay(day, today) ?? weekday(day, locale, full: true)
    }

    /// "21 – 27 Dec", or "28 Dec – 3 Jan" across a month's end.
    public static func weekSpan(_ week: [LocalDate], locale: Locale = .current) -> String {
        guard let from = week.first, let to = week.last else { return "" }
        if from.month == to.month { return "\(from.day) – \(to.day) \(month(to, locale))" }
        return "\(from.day) \(month(from, locale)) – \(to.day) \(month(to, locale))"
    }

    private static func symbols(_ locale: Locale) -> DateFormatter {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = locale
        return f
    }

    static func month(_ day: LocalDate, _ locale: Locale) -> String { symbols(locale).shortMonthSymbols[day.month - 1] }

    /// 1970-01-01 was a Thursday; the symbol arrays start on Sunday.
    static func weekday(_ day: LocalDate, _ locale: Locale, full: Bool = false) -> String {
        let sunday0 = ((day.epochDay + 4) % 7 + 7) % 7
        let f = symbols(locale)
        return full ? f.weekdaySymbols[sunday0] : f.shortWeekdaySymbols[sunday0]
    }
}

/// The one way the app says a time of day — `Clock` in `Dates.kt`. A time is its seconds since
/// local midnight.
public enum Clock {
    /// The phone's 12/24-hour setting.
    public static var phone24: Bool {
        !(DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: .current) ?? "H").contains("a")
    }

    public static func format(_ seconds: Int, is24: Bool = Clock.phone24, locale: Locale = .current) -> String {
        let hour = seconds / 3600 % 24, minute = seconds / 60 % 60
        let mm = minute < 10 ? "0\(minute)" : "\(minute)"
        if is24 { return (hour < 10 ? "0\(hour)" : "\(hour)") + ":" + mm }
        let f = DateFormatter()
        f.locale = locale
        return "\(hour % 12 == 0 ? 12 : hour % 12):\(mm) \(hour < 12 ? f.amSymbol ?? "AM" : f.pmSymbol ?? "PM")"
    }

    /// "09:00 – 10:30", or "9:00 AM – 10:30 AM".
    public static func range(_ from: Int, _ to: Int, is24: Bool = Clock.phone24, locale: Locale = .current) -> String {
        format(from, is24: is24, locale: locale) + " – " + format(to, is24: is24, locale: locale)
    }
}
