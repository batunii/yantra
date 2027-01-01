import Foundation

/// What Return, Backspace and leaving do to the lines of a page: `BlockEditing.onValueChange`,
/// `mergeBack` and the page's tail in NodePageScreen.kt, and `pruneTrailingBlanks` in
/// NodePageViewModel.kt.
public enum PageLines {
    /// What Return does to a line, given the words on either side of it.
    public enum AfterReturn: Equatable, Sendable {
        /// The words before stay; those after it, or none, open on a new line of this kind below.
        case newLine(String)
        /// Return on an empty list item: it is a note now. The way to stop making bullets.
        case leaveList
        /// On any other empty line it would only make a second one.
        case nothing
    }

    public static func afterReturn(type: String, before: String, after: String) -> AfterReturn {
        if KText.isBlank(before), KText.isBlank(after) {
            return type == NodeType.bullet || type == NodeType.numbered ? .leaveList : .nothing
        }
        return .newLine(BlockMarkdown.kindAfterReturn(type))
    }

    /// The line drawn as `block` at `index`, as the page has it now: a screen is drawn from a page read
    /// earlier, and a title may have changed since. Nil when there is no such line any more.
    public static func asItIsNow(_ block: Block, at index: Int, in blocks: [Block]) -> (block: Block, index: Int)? {
        guard let at = LineRef(block, at: index).find(in: blocks) else { return nil }
        return (blocks[at], at)
    }

    /// A line of writing with nothing written on it.
    private static func isEmpty(_ block: Block) -> Bool {
        NodeType.textual.contains(block.nodeType) && KText.isBlank(block.text ?? "")
    }

    /// Whether taking `block` away would take a page with things on it. Android counts the tasks under
    /// it; notes count here too, since they would go as well.
    private static func holdsPage(_ block: Block, _ hasPage: (String) -> Bool) -> Bool {
        if case let .task(t) = block { return !t.id.isEmpty && hasPage(t.id) }
        return false
    }

    /// The last line, when it is empty: a tap under the page goes to it instead of making another.
    public static func emptyTail(of blocks: [Block]) -> Int? {
        blocks.last.map(isEmpty) == true ? blocks.count - 1 : nil
    }

    /// Backspace on the empty line at `index`: the line above the caret goes to, when that is one of
    /// writing. Nil when nothing may happen; a task with a page of its own is never taken this way.
    public static func mergesBack(at index: Int, in blocks: [Block], hasPage: (String) -> Bool) -> Int? {
        guard blocks.indices.contains(index), index > 0, NodeType.textual.contains(blocks[index - 1].nodeType),
              !holdsPage(blocks[index], hasPage) else { return nil }
        return index - 1
    }

    /// The empty lines left behind, by index. Asked when the page is left and never while it is open.
    ///
    /// The run of them at the end goes. An empty line between others is a space somebody made, except a
    /// task: no page wants an unnamed checkbox, and nothing else would take it away.
    public static func litter(in blocks: [Block], hasPage: (String) -> Bool) -> [Int] {
        func spent(_ b: Block) -> Bool {
            if case let .task(t) = b, t.status == .done { return false }
            return isEmpty(b) && !holdsPage(b, hasPage)
        }
        let end = (blocks.lastIndex { !spent($0) } ?? -1) + 1
        return blocks.indices.filter { $0 >= end || (blocks[$0].nodeType == NodeType.task && spent(blocks[$0])) }
    }

    /// The lines after a taken one, no deeper than one step under the line now above them
    /// (`normalizeIndents`). It stops at the first line that is not too deep: iPhone lets a line be
    /// indented under nothing, and leaving the page must not undo that elsewhere.
    static func settled(_ blocks: [Block], from index: Int) -> [Block] {
        var out = blocks
        for i in out.indices where i >= index {
            let most = i == 0 ? 0 : out[i - 1].indent + 1
            guard out[i].indent > most else { break }
            out[i] = out[i].withIndent(most)
        }
        return out
    }
}

extension WorkspaceWriter {
    /// Takes the empty lines off a page that is being left. Returns how many. `opening` is the task
    /// whose page it is being left for: unnamed, it is about to be written on.
    @discardableResult
    public func removeLitter(pageId: String, opening: String? = nil) throws -> Int {
        guard let blocks = store.readPage(pageId)?.blocks else { return 0 }
        var taken = 0
        // From the end, so the lines still to go keep their places.
        for i in PageLines.litter(in: blocks, hasPage: { $0 == opening || hasPage($0) }).reversed() {
            guard try removeBlock(pageId: pageId, line: LineRef(blocks[i], at: i)) else { continue }
            taken += 1
            guard i < blocks.count - 1 else { continue }
            try editPage(pageId, change: .structural) { page in
                var p = page
                p.blocks = PageLines.settled(p.blocks, from: i)
                return p
            }
        }
        return taken
    }

    /// Whether a task has a page with anything on it.
    public func hasPage(_ taskId: String) -> Bool { store.readPage(taskId)?.blocks.isEmpty == false }
}
