import Foundation

/// How many rows of each section a list widget has room for, worked out before the view is built.
///
/// A row costs `rowCost` and a section header `headerCost` from one budget, so Today with Overdue,
/// Today and Done sections cannot draw more than the widget holds. Sections are taken in order: a
/// header is drawn only with at least one of its rows under it, and once a section does not fit,
/// none after it is drawn either (Done must not appear while Today is cut off).
public enum WidgetRows {
    public struct Section: Equatable, Sendable {
        public var rows: Int
        public var headed: Bool
        public init(rows: Int, headed: Bool) { self.rows = rows; self.headed = headed }
    }

    public static let rowCost = 2, headerCost = 1

    /// What all of it would take.
    public static func cost(_ sections: [Section]) -> Int {
        sections.reduce(0) { $0 + ($1.rows == 0 ? 0 : $1.rows * rowCost + ($1.headed ? headerCost : 0)) }
    }

    /// Rows shown per section, in the order given; zero means the section, header too, is left out.
    public static func fit(_ sections: [Section], budget: Int, rowCost: Int = rowCost, headerCost: Int = headerCost) -> [Int] {
        var left = budget
        var out: [Int] = []
        var stopped = false
        for s in sections {
            let header = s.headed ? headerCost : 0
            guard !stopped, s.rows > 0, left >= header + rowCost else {
                if s.rows > 0 { stopped = true }
                out.append(0)
                continue
            }
            let take = min(s.rows, (left - header) / rowCost)
            left -= header + take * rowCost
            out.append(take)
        }
        return out
    }

    /// The budgets the two sizes use: a header is about half a one-line row.
    public static let medium = 6, large = 14
}
