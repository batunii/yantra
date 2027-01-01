import Foundation

/// A line and what hangs under it — `data/format/BlockRuns.kt`.
///
/// Nesting on a page is indentation, and indentation is not a parent pointer: nothing in the file
/// says `a1` belongs to `A` except that it follows it one step deeper. So moving a line by itself is
/// how the tree comes apart: `A` goes to the bottom, `a1` and `a2` stay, and the first of them is
/// now the top line of the page, which cannot be indented.
public enum BlockRuns {

    /// Where the run that starts at `from` stops, exclusive: `from` itself and every line after it
    /// that sits deeper than it does.
    public static func end(_ blocks: [Block], _ from: Int) -> Int {
        let depth = blocks[from].indent
        var i = from + 1
        while i < blocks.count, blocks[i].indent > depth { i += 1 }
        return i
    }

    /// Moves the line at `from`, with everything indented under it, so that it lands where a single
    /// line moved to `to` would.
    ///
    /// `to` is the index the line has once it has been taken out of the list and put back: what a
    /// drag reports. A drop inside the run being carried leaves things as they were.
    public static func move(_ blocks: [Block], from: Int, to: Int) -> [Block] {
        guard blocks.indices.contains(from) else { return blocks }
        let end = end(blocks, from)
        let size = end - from
        let at = min(max(to, 0), blocks.count - 1)
        // Slots from..end-2 of that list are the line's own children.
        if at >= from && at < end - 1 { return blocks }
        var rest = blocks
        rest.removeSubrange(from..<end)
        let insertAt = at <= from ? at : at - (size - 1)
        if insertAt == from { return blocks }
        rest.insert(contentsOf: blocks[from..<end], at: insertAt)
        return rest
    }

    /// The `to` that `move` wants, given a `to` counted among only the lines somebody can see.
    ///
    /// A list page shows its tasks and events and nothing else, and a drag reports where the row
    /// ended up *in that list*. The file has every line. The row is put back in front of the shown
    /// line it was dropped in front of, and after the last shown line when dropped at the bottom.
    public static func slotAmong(_ blocks: [Block], from: Int, to: Int, shown: (Block) -> Bool) -> Int {
        slotAmong(blocks, from: from, to: to) { shown(blocks[$0]) }
    }

    /// The same, asked of each line by its number: what is drawn can depend on more than the line.
    static func slotAmong(_ blocks: [Block], from: Int, to: Int, shownAt: (Int) -> Bool) -> Int {
        guard blocks.indices.contains(from) else { return to }
        // Both lists without the line itself: the space `to` is counted in.
        let others = blocks.indices.filter { $0 != from }
        let seen = others.filter(shownAt)
        let at = max(to, 0)
        if at < seen.count { return others.firstIndex(of: seen[at])! }
        guard let last = seen.last else { return 0 }
        return others.firstIndex(of: last)! + 1
    }

    /// What a list page shows: its tasks, and its events except sittings (time set aside for one of
    /// its tasks, whose own row already stands for it).
    public static func shownOnListPage(_ block: Block) -> Bool {
        switch block {
        case .task: return true
        case let .event(e): return e.forTaskId == nil
        default: return false
        }
    }

    /// The one rule indentation obeys: the first line sits flush left, and no line is more than one
    /// step deeper than the line above it. Every write that changes a run ends here.
    public static func normalized(_ blocks: [Block]) -> [Block] {
        var ceiling = 0
        return blocks.map { b in
            let fixed = min(max(b.indent, 0), ceiling)
            ceiling = fixed + 1
            return fixed == b.indent ? b : b.withIndent(fixed)
        }
    }
}
