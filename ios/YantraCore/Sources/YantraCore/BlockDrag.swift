import Foundation

/// Which part of a block a finger took hold of — `Grab` in `TimelineView.kt`.
public enum BlockGrab: String, Sendable {
    /// The body: the whole block travels and keeps its length.
    case move = "MOVE"
    /// The top edge: the start moves and the end stays where it is.
    case top = "TOP"
    /// The foot: the end moves and the start stays.
    case bottom = "BOTTOM"
}

/// What a finger is doing to a block right now, in minutes past midnight — `DragState`.
public struct BlockDrag: Equatable, Sendable {
    public var nodeId: String
    public var startMinute: Int, endMinute: Int
    public var grab: BlockGrab

    public init(nodeId: String, startMinute: Int, endMinute: Int, grab: BlockGrab) {
        self.nodeId = nodeId; self.startMinute = startMinute; self.endMinute = endMinute; self.grab = grab
    }

    /// The same block after a finger has moved `by` minutes, whichever part of it was taken hold of.
    ///
    /// A block cannot be pulled through itself: each end stops the shortest block short of the other.
    public func stretched(_ by: Int) -> BlockDrag {
        var d = self
        let day = TimelineLayout.minutesInDay, least = TimelineLayout.minBlockMinutes
        switch grab {
        case .bottom: d.endMinute = min(max(endMinute + by, startMinute + least), day)
        case .top: d.startMinute = max(min(startMinute + by, endMinute - least), 0)
        case .move:
            let length = endMinute - startMinute
            d.startMinute = max(0, min(startMinute + by, day - length))
            d.endMinute = d.startMinute + length
        }
        return d
    }

    /// Where it lands: the quarter hour, from whichever end was being held.
    ///
    /// **One difference from Android.** A block whose length is not a whole number of quarters, let go
    /// at the foot of the day, snaps there to a start that runs it past midnight, and a block that
    /// crosses midnight leaves the hours. Here it takes the quarter before instead, and stays on the
    /// day it was dropped on.
    public func snapped() -> BlockDrag {
        var d = self
        let least = TimelineLayout.minBlockMinutes, quarter = TimelineLayout.snapMinutes
        switch grab {
        case .bottom: d.endMinute = min(max(TimelineLayout.snap(endMinute), startMinute + least), TimelineLayout.minutesInDay)
        case .top: d.startMinute = max(min(TimelineLayout.snap(startMinute), endMinute - least), 0)
        case .move:
            let length = endMinute - startMinute
            let last = (TimelineLayout.minutesInDay - length) / quarter * quarter
            d.startMinute = min(TimelineLayout.snap(startMinute), last)
            d.endMinute = d.startMinute + length
        }
        return d
    }

    /// "9:05–10:30", drawn on the block while it is held.
    public var words: String { TimelineLayout.clockSpan(startMinute, endMinute) }
}

/// A block under a held finger, from the moment the press ripens to the moment it ends.
///
/// The arithmetic is from where the finger went down to where it is now, not event by event: Android
/// drops the part of a minute left over from each touch event, so a slow drag lags behind the finger.
///
/// Nothing is written while it is held, and nothing at all unless `release` is asked and says so: a
/// gesture the system takes away is simply forgotten.
public struct BlockHold: Equatable, Sendable {
    /// What letting go asks for.
    public enum Release: Equatable, Sendable {
        /// It went nowhere: the finger was pointing at the block.
        case select
        case write(BlockDrag)
        /// The block is not what was picked up any more.
        case nothing
    }

    /// How far a held finger may wander, in points, and still be holding still.
    public static let slop: Double = 6

    /// The block as it was when it was picked up.
    public let block: TimedBlock
    public let grab: BlockGrab
    /// Whether the finger ever went anywhere.
    public private(set) var moved = false
    public private(set) var drag: BlockDrag
    /// The minute of the day the finger went down on.
    private let from: Double

    /// `y` is down from the top of the day. Nil for a block nothing may be written to.
    public init?(_ block: TimedBlock, grab: BlockGrab, at y: Double, hourHeight: Double) {
        guard TimelineLayout.canMove(block.item), hourHeight > 0 else { return nil }
        self.block = block
        self.grab = grab
        from = y / hourHeight * 60
        drag = BlockDrag(nodeId: block.item.nodeId, startMinute: block.startMinute, endMinute: block.endMinute, grab: grab)
    }

    private var origin: BlockDrag {
        BlockDrag(nodeId: block.item.nodeId, startMinute: block.startMinute, endMinute: block.endMinute, grab: grab)
    }

    public mutating func move(to y: Double, hourHeight: Double) {
        guard hourHeight > 0 else { return }
        let by = y / hourHeight * 60 - from
        if !moved, abs(by) * hourHeight / 60 < BlockHold.slop { return }
        moved = true
        drag = origin.stretched(Int(by.rounded()))
    }

    /// What to do on letting go, with `blocks` what is on the day now.
    public func release(among blocks: [TimedBlock]) -> Release {
        guard moved else { return .select }
        // Nothing asked of the file when it lands where it was: the same span written back is an empty
        // change in somebody's history for the sake of a press.
        let landed = drag.snapped()
        if landed == origin { return .select }
        // Gone, or moved by something else meanwhile (a sync): the finger was on what used to be there.
        guard blocks.contains(where: {
            $0.item.nodeId == block.item.nodeId && $0.startMinute == block.startMinute && $0.endMinute == block.endMinute
        }) else { return .nothing }
        return .write(landed)
    }

    /// The same change a drag of `minutes` makes, for VoiceOver's actions. Nil when there is nothing to
    /// change: the end of the day, the shortest a block can be, or a block that is not ours.
    public static func nudged(_ block: TimedBlock, _ grab: BlockGrab, by minutes: Int) -> BlockDrag? {
        guard let hold = BlockHold(block, grab: grab, at: 0, hourHeight: 60) else { return nil }
        let landed = hold.origin.stretched(minutes).snapped()
        return landed == hold.origin ? nil : landed
    }
}

/// A range being marked out on the bare hours — `TapTargets` in `TimelineView.kt`.
///
/// The press takes the nearest quarter and a quarter hour of it at once, so there is something to see
/// before the finger has moved; the far end then follows the finger, and lands on a quarter.
///
/// It may be pulled upward too. Android stops at the quarter it began with; the iPhone never has.
public struct RangeMark: Equatable, Sendable {
    public private(set) var start: Int, end: Int
    private let anchor: Int
    private let from: Double
    private var moved = false

    public init(at y: Double, hourHeight: Double) {
        let quarter = TimelineLayout.snapMinutes
        from = hourHeight > 0 ? y / hourHeight * 60 : 0
        anchor = max(0, min(TimelineLayout.snap(Int(from)), TimelineLayout.minutesInDay - quarter))
        start = anchor
        end = anchor + quarter
    }

    public mutating func move(to y: Double, hourHeight: Double) {
        guard hourHeight > 0 else { return }
        let now = y / hourHeight * 60, quarter = TimelineLayout.snapMinutes
        if !moved, abs(now - from) * hourHeight / 60 < BlockHold.slop { return }
        moved = true
        let by = Int((now - from).rounded())
        if anchor > 0, TimelineLayout.snap(max(0, anchor + by)) < anchor {
            start = max(0, anchor + by)
            end = anchor
        } else {
            start = anchor
            end = max(anchor + quarter, min(anchor + quarter + by, TimelineLayout.minutesInDay))
        }
    }

    /// The range as it is asked about: both ends on a quarter.
    public var landed: (start: Int, end: Int) { (TimelineLayout.snap(start), TimelineLayout.snap(end)) }

    public var words: String { TimelineLayout.clockSpan(start, end) }
}

/// Where a block is drawn on its day, in points from the day's top left.
public struct BlockFrame: Equatable, Sendable {
    public var x: Double, y: Double, width: Double, height: Double
    public init(x: Double, y: Double, width: Double, height: Double) {
        self.x = x; self.y = y; self.width = width; self.height = height
    }
}

extension TimelineLayout {
    /// Everything snaps to the quarter hour.
    public static let snapMinutes = 15

    /// The nearest quarter hour. A block that lands at 14:07 because that is where a thumb was is a
    /// block nobody chose.
    public static func snap(_ minute: Int) -> Int { (minute + snapMinutes / 2) / snapMinutes * snapMinutes }

    /// Somebody else's meeting has no line of ours behind it, so there is nothing a drag could write.
    public static func canMove(_ item: DayItem) -> Bool {
        if case .device = item { return false }
        return true
    }

    /// How much of each end of a block is a handle rather than somewhere to grab and move it.
    public static let grip: Double = 18

    /// Which part of a block `height` tall was taken hold of, `y` down from its top.
    ///
    /// The ends are never more than a third of it each, so the middle is always somewhere to take hold
    /// of the whole thing.
    public static func grab(at y: Double, height: Double) -> BlockGrab {
        let end = min(grip, height / 3)
        if y <= end { return .top }
        return height - y <= end ? .bottom : .move
    }

    /// Where a block is drawn. One answer for the drawing and for what a finger is on.
    public static func frame(start: Int, end: Int, column: Int, columns: Int, laneWidth: Double, hourHeight: Double) -> BlockFrame {
        let minute = hourHeight / 60, width = (laneWidth - 6) / Double(max(columns, 1))
        return BlockFrame(x: 3 + Double(column) * width, y: Double(start) * minute,
                          width: max(width - 3, 24), height: max(Double(end - start) * minute - 2, 16))
    }

    /// The block at a point on the day: the last drawn, where two are.
    public static func block(atX x: Double, y: Double, in blocks: [TimedBlock], laneWidth: Double, hourHeight: Double) -> TimedBlock? {
        blocks.last { b in
            let f = frame(start: b.startMinute, end: b.endMinute, column: b.column, columns: b.columns,
                          laneWidth: laneWidth, hourHeight: hourHeight)
            return x >= f.x && x < f.x + f.width && y >= f.y && y < f.y + f.height
        }
    }

    /// "9:05–10:30": the hours as the day's own numbers say them, and midnight at the foot is 0:00.
    static func clockSpan(_ start: Int, _ end: Int) -> String {
        func clock(_ m: Int) -> String { "\(m / 60 % 24):" + (m % 60 < 10 ? "0" : "") + "\(m % 60)" }
        return clock(start) + "–" + clock(end)
    }
}
