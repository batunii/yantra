import Foundation

/// Which line of a page somebody has open. A page's lines are addressed by position, and a sync can
/// move them while one is being typed on, so the writer is given this and finds the line again.
///
/// A task or an event is its id. Anything else has none, so it is its kind and its words.
public struct LineRef: Equatable, Sendable {
    /// Where it was last seen.
    public var index: Int
    public var type: String
    /// A task's or an event's; empty otherwise.
    public var id: String
    public var text: String

    public init(_ block: Block, at index: Int) {
        self.index = index
        type = block.nodeType
        id = LineRef.id(of: block)
        text = block.text ?? ""
    }

    private static func id(of block: Block) -> String {
        switch block {
        case let .task(t): return t.id
        case let .event(e): return e.id
        default: return ""
        }
    }

    private func matches(_ block: Block) -> Bool {
        let other = LineRef.id(of: block)
        if !id.isEmpty { return other == id }
        return other.isEmpty && block.nodeType == type && (block.text ?? "") == text
    }

    /// Where the line is now: where it was if it is still there, else the nearest that matches. Two
    /// lines without ids that match say the same thing, so either loses nothing. Nil when it has gone.
    public func find(in blocks: [Block]) -> Int? {
        if blocks.indices.contains(index), matches(blocks[index]) { return index }
        return blocks.indices.filter { matches(blocks[$0]) }.min { abs($0 - index) < abs($1 - index) }
    }
}
