import Foundation

/// What the tray of tasks under the day says — `TaskRail.kt`.
///
/// The first chip is the day on screen. When that is another day it holds the day's own tasks and,
/// under them, today's still waiting for a time: paging to tomorrow is often how today's leftovers get
/// moved there, so they stay in reach. The chips themselves never move or multiply.
public enum RailTray {
    public struct Chip: Equatable, Sendable {
        public var bucket: RailBucket
        public var name: String
        public var count: Int
    }

    /// A run of tasks on one shelf, with the words over it, or the words instead of it.
    public struct Run: Equatable, Sendable {
        public var heading: String?
        public var empty: String?
        public var tasks: [Node]
    }

    /// A shelf's name. The day's own shelf is named for the day being planned: "Tomorrow", "Wed 23".
    public static func name(_ shelf: RailBucket, day: LocalDate, today: LocalDate = .today(), locale: Locale = .current) -> String {
        guard shelf == .day else { return shelf.label }
        return Dates.relativeDay(day, today) ?? "\(Dates.weekday(day, locale)) \(day.day)"
    }

    /// What an empty shelf says. Each means something different, so none of them says "No items".
    public static func emptyWords(_ shelf: RailBucket, day: LocalDate, today: LocalDate = .today(), locale: Locale = .current) -> String {
        switch shelf {
        case .today: return "Nothing due today."
        case .day:
            switch day.epochDay - today.epochDay {
            case 1: return "Nothing due tomorrow."
            case -1: return "Nothing due yesterday."
            default: return "Nothing due that day."
            }
        case .soon: return "No deadlines coming up."
        case .undated: return "Everything has a date."
        case .other: return "Nothing else waiting."
        }
    }

    /// The four chips, always all four.
    public static func chips(_ shelves: [RailBucket: [Node]], day: LocalDate, today: LocalDate = .today(), locale: Locale = .current) -> [Chip] {
        RailBucket.allCases.filter { $0 != .day }.map { shelf in
            let first = shelf == .today
            let count = (shelves[shelf]?.count ?? 0) + (first ? shelves[.day]?.count ?? 0 : 0)
            let named: RailBucket = first && shelves[.day] != nil ? .day : shelf
            return Chip(bucket: shelf, name: name(named, day: day, today: today, locale: locale), count: count)
        }
    }

    /// What is under a chip, top to bottom.
    public static func runs(_ shelf: RailBucket, _ shelves: [RailBucket: [Node]], day: LocalDate, today: LocalDate = .today(), locale: Locale = .current) -> [Run] {
        let shown: RailBucket = shelf == .day ? .today : shelf
        let tasks = shelves[shown] ?? []
        func empty(_ s: RailBucket) -> Run { Run(heading: nil, empty: emptyWords(s, day: day, today: today, locale: locale), tasks: []) }
        guard shown == .today, let own = shelves[.day] else {
            return [tasks.isEmpty ? empty(shown) : Run(heading: nil, empty: nil, tasks: tasks)]
        }
        var out = [own.isEmpty ? empty(.day) : Run(heading: nil, empty: nil, tasks: own)]
        if !tasks.isEmpty { out.append(Run(heading: "Still today", empty: nil, tasks: tasks)) }
        return out
    }
}
