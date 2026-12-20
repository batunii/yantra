package ie.shoonya.yantra.data.format

/**
 * Text selected across the blocks of a page, and what Copy, Delete and the marks do to it.
 *
 * A page is one block per line, each its own field, so a selection that runs from the middle of one
 * paragraph into the middle of another is not something any single field knows about. The screen
 * draws it; this is the arithmetic of acting on it, on the page's [Block]s, so it can be tested and
 * so the writer can apply it to the file in one write.
 *
 * A point is a block's position on the page and an offset into its **stored** text — the string
 * with its `==` and `<u>` in it, which is what the field's offsets are once mapped back from what is
 * drawn. Sketches, pictures and events have no text: they are whole units, in or out.
 *
 * **Markers stay balanced.** A selection that starts or ends inside `==a highlight==` or
 * `<u>an underline</u>` cuts through a pair of markers, and the half left behind would otherwise
 * show its markers as characters (`foo ==ba`). Every cut goes through [slice], which closes what it
 * leaves open and reopens what it enters, and a join cancels a close and an open of the same kind
 * that end up touching — so deleting from inside one highlight to inside the next leaves one.
 */
object PageText {

    data class Point(val block: Int, val offset: Int) : Comparable<Point> {
        override fun compareTo(other: Point): Int =
            compareValuesBy(this, other, { it.block }, { it.offset })
    }

    /** The text a block carries, or null for the ones that are whole units. */
    fun textOf(b: Block): String? = when (b) {
        is Prose -> b.text
        is Heading -> b.text
        is Bullet -> b.text
        is Numbered -> b.text
        is TaskRef -> b.title
        is InkRef, is ImageRef, is EventRef -> null
    }

    private fun withText(b: Block, text: String): Block = when (b) {
        is Prose -> b.copy(text = text, raw = null)
        is Heading -> b.copy(text = text, raw = null)
        is Bullet -> b.copy(text = text, raw = null)
        is Numbered -> b.copy(text = text, raw = null)
        is TaskRef -> b.copy(title = text, raw = null)
        else -> b
    }

    /** What a selection covers of block [k]: an offset range into its text. */
    private fun spanOf(k: Int, text: String, start: Point, end: Point): IntRange {
        val from = if (k == start.block) start.offset.coerceIn(0, text.length) else 0
        val to = if (k == end.block) end.offset.coerceIn(0, text.length) else text.length
        return from until maxOf(from, to)
    }

    private fun ordered(a: Point, b: Point) = if (a <= b) a to b else b to a

    // ---- cutting text without breaking its marks ----

    /** One cut: the text kept, with the markers it had to close or reopen to stay whole. */
    private class Cut(val lead: String, val open: List<Pair<Markdown.Kind, String>>, val body: String,
                      val close: List<Pair<Markdown.Kind, String>>, val trail: String) {
        override fun toString() =
            lead + open.joinToString("") { it.second } + body + close.joinToString("") { it.second } + trail
    }

    private fun cut(text: String, from: Int, to: Int): Cut {
        var a = from.coerceIn(0, text.length)
        var b = to.coerceIn(0, text.length)
        val runs = Markdown.runs(text)
        // A cut that falls *inside* a marker is moved to its edge: half of `==` is not a thing.
        repeat(2) {
            runs.forEach { r ->
                val innerEnd = r.inner.last + 1
                if (a > r.outer.first && a <= r.inner.first) a = r.inner.first
                if (a >= innerEnd && a <= r.outer.last && innerEnd <= r.outer.last) a = r.outer.last + 1
                if (b > r.outer.first && b <= r.inner.first) b = r.outer.first
                if (b > innerEnd && b <= r.outer.last) b = innerEnd
            }
        }
        if (a >= b) return Cut("", emptyList(), "", emptyList(), "")
        val raw = text.substring(a, b)
        // Runs the slice starts inside (its opening marker left behind) and ends inside (its closing
        // one left behind), and that it actually holds some of the words of.
        val opens = runs.filter { r -> a > r.outer.first && a <= r.inner.last && b > r.inner.first }
            .sortedBy { it.outer.first }
            .map { it.kind to text.substring(it.outer.first, it.inner.first) }
        val closes = runs.filter { r -> b <= r.inner.last + 1 && b < r.outer.last + 1 && a < r.inner.last + 1 && b > r.inner.first }
            .sortedByDescending { it.outer.first }
            .map { it.kind to text.substring(it.inner.last + 1, it.outer.last + 1) }
        if (raw.isBlank() || (opens.isEmpty() && closes.isEmpty())) return Cut("", emptyList(), raw, emptyList(), "")
        // Markers sit against words, never against a space — `== word==` is not a highlight.
        val lead = if (opens.isEmpty()) "" else raw.takeWhile { it.isWhitespace() }
        val trail = if (closes.isEmpty()) "" else raw.substring(lead.length).takeLastWhile { it.isWhitespace() }
        val body = raw.substring(lead.length, raw.length - trail.length)
        return Cut(lead, opens, body, closes, trail)
    }

    /** [text] from [from] to [to], with every mark it cuts through closed or reopened. */
    fun slice(text: String, from: Int, to: Int): String = cut(text, from, to).toString()

    /**
     * [text] up to [from] joined to [other] from [to] — a delete across one or two blocks. Where the
     * left half closes a mark and the right half reopens the same kind, touching, the pair goes, so
     * the mark the deletion went through stays one mark.
     */
    fun join(text: String, from: Int, other: String, to: Int): String {
        val left = cut(text, 0, from)
        val right = cut(other, to, other.length)
        val close = left.close.toMutableList()
        val open = right.open.toMutableList()
        if (left.trail.isEmpty() && right.lead.isEmpty()) {
            // The outermost close of the left meets the outermost open of the right first.
            while (close.isNotEmpty() && open.isNotEmpty() && close.last().first == open.first().first) {
                close.removeAt(close.lastIndex)
                open.removeAt(0)
            }
        }
        return Cut(left.lead, left.open, left.body, close, left.trail).toString() +
            Cut(right.lead, open, right.body, right.close, right.trail).toString()
    }

    // ---- the three actions ----

    /**
     * The selection as blocks, for the clipboard. A block entered mid-text is plain text — copying
     * the end of a bullet copies words, not a bullet — and one entered from its start keeps its
     * kind, cut where the selection ends. Whole units in the middle come as they are; the caller
     * decides what of them a clipboard can hold.
     */
    fun copy(blocks: List<Block>, from: Point, to: Point): List<Block> {
        val (start, end) = ordered(from, to)
        val out = ArrayList<Block>()
        for (k in start.block..end.block) {
            val b = blocks.getOrNull(k) ?: continue
            val text = textOf(b)
            if (text == null) { out += b; continue }
            val span = spanOf(k, text, start, end)
            val words = slice(text, span.first, span.last + 1)
            if (words.isEmpty() && (k == start.block || k == end.block) && start.block != end.block) continue
            out += if (span.first > 0) Prose(words, b.indent) else withText(b, words)
        }
        return out
    }

    /** A delete: what the page becomes, and the blocks that left it (whose files go too). */
    class Deleted(val blocks: List<Block>, val removed: List<Block>)

    /**
     * Removes what the selection covers, as an editor does.
     *
     * Within one block, the words go. Across blocks: the first keeps what precedes the selection,
     * the last keeps what follows it, everything between goes, and the two remainders are joined
     * into the first — Backspace at the start of a line, done once.
     *
     * **A task is not joined.** Its line is its identity — the `^id` that its own page, its
     * sittings and its reminders are filed under — so a task at either end keeps its line, trimmed,
     * and is removed only when the selection covers its whole title. Joining into it, or it into a
     * paragraph, would quietly turn one task into another or strand its page. Whole units are in or
     * out: covered at all, they go.
     */
    fun delete(blocks: List<Block>, from: Point, to: Point): Deleted {
        val (start, end) = ordered(from, to)
        if (start == end) return Deleted(blocks, emptyList())
        val removed = ArrayList<Block>()
        val out = blocks.toMutableList()
        if (start.block == end.block) {
            val b = blocks[start.block]
            val text = textOf(b)
            if (text == null) {
                removed += b
                out.removeAt(start.block)
            } else {
                val span = spanOf(start.block, text, start, end)
                out[start.block] = withText(b, join(text, span.first, text, span.last + 1))
            }
            return Deleted(out, removed)
        }
        val a = blocks[start.block]
        val z = blocks[end.block]
        val aText = textOf(a)
        val zText = textOf(z)
        // null: the block goes.
        val first: Block? = when {
            aText == null -> null
            a is TaskRef && start.offset <= 0 -> null
            else -> a
        }
        val last: Block? = when {
            zText == null -> null
            z is TaskRef && end.offset >= zText.length -> null
            else -> z
        }
        val joinable = first != null && last != null && first !is TaskRef && last !is TaskRef
        val keptFirst = first?.let {
            if (joinable) withText(it, join(aText!!, start.offset.coerceIn(0, aText.length), zText!!, end.offset.coerceIn(0, zText.length)))
            else withText(it, slice(aText!!, 0, start.offset))
        }
        val keptLast = last?.takeIf { !joinable }?.let { withText(it, slice(zText!!, end.offset, zText.length)) }

        val result = ArrayList<Block>(blocks.size)
        blocks.forEachIndexed { k, b ->
            when {
                k < start.block || k > end.block -> result += b
                k == start.block -> if (keptFirst != null) result += keptFirst else removed += b
                k == end.block -> if (keptLast != null) result += keptLast else if (!joinable) removed += b
                else -> removed += b
            }
        }
        // The last block's line went into the first; it is gone as a line, though nothing it owned
        // was a file (it is never a task — see above).
        return Deleted(result, removed)
    }

    /**
     * Highlights or underlines what the selection covers, block by block — prose only, as a mark
     * in one block is (a task title is a name and carries none).
     *
     * One decision for the whole selection, as one field makes it for its words: if every covered
     * span already wears the mark, it comes off them all; otherwise it goes on the ones without it.
     * Deciding per block would light half a selection and clear the other half for one tap.
     */
    fun mark(blocks: List<Block>, from: Point, to: Point, kind: Markdown.Kind): List<Block> {
        val (start, end) = ordered(from, to)
        val spans = (start.block..end.block).mapNotNull { k ->
            val b = blocks.getOrNull(k) ?: return@mapNotNull null
            if (b is TaskRef) return@mapNotNull null
            val text = textOf(b) ?: return@mapNotNull null
            val span = spanOf(k, text, start, end)
            if (text.substring(span.first, span.last + 1).isBlank()) null else Triple(k, text, span)
        }
        if (spans.isEmpty()) return blocks
        val allOn = spans.all { (_, text, span) -> Markdown.isMarked(text, span.first, span.last + 1, kind) }
        val out = blocks.toMutableList()
        spans.forEach { (k, text, span) ->
            val on = Markdown.isMarked(text, span.first, span.last + 1, kind)
            if (on == allOn) {
                Markdown.toggleMark(text, span.first, span.last + 1, kind)?.let { (next, _) -> out[k] = withText(out[k], next) }
            }
        }
        return out
    }
}
