package ie.shoonya.yantra.data.format

/**
 * A line and what hangs under it.
 *
 * Nesting on a page is indentation, and indentation is not a parent pointer: there is nothing in
 * the file that says `a1` belongs to `A` except that it follows it one step deeper. So the tree is
 * only ever as intact as the code that moves lines is careful to keep it, and moving a line by
 * itself is how it comes apart — `A` goes to the bottom, `a1` and `a2` stay, and the first of them
 * is now the top line of the page, which cannot be indented, so it is flattened and the nesting is
 * gone from the file.
 */
object BlockRuns {

    /**
     * Where the run that starts at [from] stops, exclusive: [from] itself and every line after it
     * that sits deeper than it does.
     */
    fun end(blocks: List<Block>, from: Int): Int {
        val depth = blocks[from].indent
        var i = from + 1
        while (i < blocks.size && blocks[i].indent > depth) i++
        return i
    }

    /**
     * Moves the line at [from], with everything indented under it, so that it lands where a single
     * line moved to [to] would.
     *
     * [to] means what it always has for a lone line: the index the line has once it has been taken
     * out of the list and put back. That is what a drag reports, because the drag moves one row at a
     * time through the order it shows. A drop that lands *inside* the run being carried — between
     * the line and its own children — leaves things as they were, since there is nowhere in its own
     * subtree for it to go.
     *
     * Returns [blocks] itself when nothing moves, so a caller can tell cheaply.
     */
    fun move(blocks: List<Block>, from: Int, to: Int): List<Block> {
        if (from !in blocks.indices) return blocks
        val end = end(blocks, from)
        val size = end - from
        // Where the line would be in the list without it: the same index space `to` is in.
        val at = to.coerceIn(0, blocks.size - 1)
        // Slots from..end-2 of that list are the line's own children.
        if (at in from until end - 1) return blocks
        val rest = blocks.subList(0, from) + blocks.subList(end, blocks.size)
        val insertAt = if (at <= from) at else at - (size - 1)
        if (insertAt == from) return blocks
        return rest.subList(0, insertAt) + blocks.subList(from, end) + rest.subList(insertAt, rest.size)
    }

    /**
     * The [to] that [move] wants, given a [to] counted among only the lines somebody can see.
     *
     * A list page shows its tasks and events and nothing else, and a drag reports where the row
     * ended up *in that list*. The file has every line. While a list holds only tasks the two
     * counts are the same, which is why this went unnoticed; put one paragraph on the page — typed
     * into the file, or left by a conversion — and every drop below it lands a line short of where
     * it was let go, and a drop onto the slot the miscount says the row already has does nothing
     * at all.
     *
     * The row is put back in front of the shown line it was dropped in front of, and after the
     * last shown line when it was dropped at the bottom. Lines nobody was shown stay where they are.
     * When everything is shown this returns [to] unchanged.
     */
    fun slotAmong(blocks: List<Block>, from: Int, to: Int, shown: (Block) -> Boolean): Int {
        if (from !in blocks.indices) return to
        // Both lists without the line itself: the space `to` is counted in.
        val others = blocks.indices.filter { it != from }
        val seen = others.filter { shown(blocks[it]) }
        val before = seen.getOrNull(to.coerceAtLeast(0))
        if (before != null) return others.indexOf(before)
        val last = seen.lastOrNull() ?: return 0
        return others.indexOf(last) + 1
    }
}
