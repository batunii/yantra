import Foundation

/// A row being carried up and down its page: `BlockDrag` and `settleTarget` in NodePageScreen.kt.
///
/// The page reads in the new order under the finger, and nothing is written until the finger goes up.
/// Only the row itself travels; what is indented under it stays drawn where it is and follows when the
/// page is written (`BlockRuns.move`), as on Android.
///
/// Everything is in the coordinates of the column of rows. Where the rows are is worked out from their
/// heights and never measured again while one is carried: what is measured then is moving.
public struct RowLift<Key: Hashable>: Equatable {
    public struct Row: Equatable {
        public let key: Key
        public let top: Double, height: Double
        public init(key: Key, top: Double, height: Double) { self.key = key; self.top = top; self.height = height }
    }

    public let key: Key
    /// The page as it reads now.
    public private(set) var order: [Key]
    private let rows: [Row]
    private let at: [Key: Int]
    private let gap: Double
    public let origin: Double
    /// Where each slot is, by the row in it, in the order as it reads now.
    private var slots: [Key: Double] = [:]
    /// How far down the row the finger landed, so it stays held there.
    private let grab: Double
    private var pointer: Double
    /// The furthest the finger has been from where it landed.
    public private(set) var travel: Double = 0
    /// Whether the row has changed places at all, if only to come back.
    public private(set) var moved = false

    /// How far a finger may stray and still be holding: past it, letting go is a drop, not a hold.
    public static var slop: Double { 10 }

    /// Nil when there is no such row, or a key is there twice.
    public init?(_ key: Key, of rows: [Row], at pointer: Double) {
        var at: [Key: Int] = [:]
        for (i, row) in rows.enumerated() where at.updateValue(i, forKey: row.key) != nil { return nil }
        guard let mine = at[key] else { return nil }
        self.key = key
        self.rows = rows
        self.at = at
        order = rows.map(\.key)
        gap = rows.count > 1 ? rows[1].top - rows[0].top - rows[0].height : 0
        origin = pointer
        // Held within the row, wherever that has got to: closing the line being written moves the page.
        grab = min(max(pointer - rows[mine].top, 0), rows[mine].height)
        self.pointer = pointer
        place()
    }

    private func height(_ key: Key) -> Double { rows[at[key]!].height }

    private mutating func place() {
        var top = rows.first?.top ?? 0
        for k in order {
            slots[k] = top
            top += height(k) + gap
        }
    }

    private func slot(_ key: Key) -> Double { slots[key] ?? 0 }

    /// The finger is here. True when the row has changed places.
    ///
    /// It does so once its leading edge, the one going the way it is going, is past the middle of the
    /// row next to it. Not the finger: a tall picture held near its foot would have to be dragged its
    /// own height further, and between rows of different heights it would swap straight back.
    public mutating func move(to pointer: Double) -> Bool {
        self.pointer = pointer
        travel = max(travel, abs(pointer - origin))
        var changed = false
        // More than one at a time for a quick finger, and never more than there are.
        for _ in rows where step() { changed = true }
        if changed { moved = true }
        return changed
    }

    private mutating func step() -> Bool {
        guard let i = order.firstIndex(of: key) else { return false }
        let top = pointer - grab, bottom = top + height(key)
        if i > 0, top < slot(order[i - 1]) + height(order[i - 1]) / 2 {
            order.swapAt(i, i - 1)
            place()
            return true
        }
        if i + 1 < order.count, bottom > slot(order[i + 1]) + height(order[i + 1]) / 2 {
            order.swapAt(i, i + 1)
            place()
            return true
        }
        return false
    }

    /// How far from where it was laid out a row is drawn: the carried one under the finger, the others
    /// in the order as it reads.
    public func offset(of key: Key) -> Double {
        guard let i = at[key] else { return 0 }
        if key == self.key { return pointer - grab - rows[i].top }
        return slot(key) - rows[i].top
    }

    /// Where in the rows it has been put, or nil when that is where it was.
    public var target: Int? {
        guard moved, let to = order.firstIndex(of: key), to != at[key] else { return nil }
        return to
    }

    /// How fast the page goes along under a finger near its edge, from -1 to 1 (`autoScrollBand`): the
    /// further into the band, the faster. Nothing until the finger has travelled, or a row picked up
    /// near an edge would set the page off.
    public func push(at y: Double, of viewport: Double, band: Double = 72, arms: Double = 20) -> Double {
        guard viewport > 0, travel >= arms else { return 0 }
        if y < band { return max(-1, -(1 - y / band)) }
        if y > viewport - band { return min(1, (y - (viewport - band)) / band) }
        return 0
    }
}
