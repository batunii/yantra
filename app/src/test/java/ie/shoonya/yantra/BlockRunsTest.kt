package ie.shoonya.yantra

import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.BlockRuns
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Moving a line moves what is indented under it.
 *
 * Nesting is indentation and nothing else — no parent pointer anywhere in the file — so a drag that
 * took only the line it was holding left its children behind to attach themselves to whatever now
 * stood above them, or, when nothing did, to be flattened to the top level by the indent rule. The
 * tree was lost from the file, not just from view.
 */
class BlockRunsTest {

    private fun t(title: String, indent: Int = 0): Block = TaskRef(id = title, title = title, indent = indent)

    private fun shape(blocks: List<Block>) = blocks.map { "${"  ".repeat(it.indent)}${(it as TaskRef).title}" }

    private val tree = listOf(t("A"), t("a1", 1), t("a2", 1), t("a21", 2), t("B"), t("C"))

    @Test
    fun `a run is the line and everything deeper under it`() {
        assertEquals(4, BlockRuns.end(tree, 0))   // A, a1, a2, a21
        assertEquals(4, BlockRuns.end(tree, 2))   // a2, a21 — stops at B, which is not deeper
        assertEquals(5, BlockRuns.end(tree, 4))   // B alone
    }

    @Test
    fun `dragging a parent down carries its children`() {
        // `to` counts in the list without the dragged line: [a1, a2, a21, B, C], so 5 is the end...
        assertEquals(
            listOf("B", "C", "A", "  a1", "  a2", "    a21"),
            shape(BlockRuns.move(tree, from = 0, to = 5)),
        )
        // ...and 4 is the slot just before C, which is where a drag past B reports.
        assertEquals(
            listOf("B", "A", "  a1", "  a2", "    a21", "C"),
            shape(BlockRuns.move(tree, from = 0, to = 4)),
        )
    }

    @Test
    fun `dragging a parent up carries its children`() {
        val moved = BlockRuns.move(tree, from = 4, to = 0)
        assertEquals(listOf("B", "A", "  a1", "  a2", "    a21", "C"), shape(moved))
        // ...and a line below, moved above a parent, takes nothing it should not.
        assertEquals(
            listOf("C", "A", "  a1", "  a2", "    a21", "B"),
            shape(BlockRuns.move(tree, from = 5, to = 0)),
        )
    }

    @Test
    fun `a child moves with its own children and keeps its depth`() {
        // a2 and a21 leave A and land before C; the normaliser, not the mover, decides their depth.
        val moved = BlockRuns.move(tree, from = 2, to = 4)
        assertEquals(listOf("A", "  a1", "B", "  a2", "    a21", "C"), shape(moved))
    }

    @Test
    fun `a line with nothing under it moves exactly as it always did`() {
        val flat = listOf(t("a"), t("b"), t("c"))
        assertEquals(listOf("b", "a", "c"), shape(BlockRuns.move(flat, from = 1, to = 0)))
        assertEquals(listOf("b", "c", "a"), shape(BlockRuns.move(flat, from = 0, to = 2)))
        assertEquals(listOf("a", "c", "b"), shape(BlockRuns.move(flat, from = 1, to = 99)))
    }

    @Test
    fun `dropping a parent among its own children changes nothing`() {
        assertSame(tree, BlockRuns.move(tree, from = 0, to = 1))
        assertSame(tree, BlockRuns.move(tree, from = 0, to = 2))
    }

    @Test
    fun `dropping a line where it already is changes nothing`() {
        assertSame(tree, BlockRuns.move(tree, from = 0, to = 0))
        assertSame(tree, BlockRuns.move(tree, from = 4, to = 4))
    }

    @Test
    fun `an index that is not a line is left alone`() {
        assertSame(tree, BlockRuns.move(tree, from = -1, to = 0))
        assertSame(tree, BlockRuns.move(tree, from = 6, to = 0))
    }

    /** What moving the line alone did, for the record: the children are stranded at the top. */
    @Test
    fun `moving only the line strands its children`() {
        val lineOnly = tree.toMutableList().also { val a = it.removeAt(0); it.add(3, a) }
        assertEquals("a1", (lineOnly.first() as TaskRef).title)
        assertEquals(1, lineOnly.first().indent)   // the top line of a page cannot be indented
    }

    // ---- a drop counted among only the lines that are shown ----

    private val mixed = listOf(Prose("a note nobody is shown", 0), t("a"), Prose("another", 0), t("b"), t("c"))
    private val isTask = { b: Block -> b is TaskRef }
    private fun text(bs: List<Block>) = bs.map { (it as? TaskRef)?.title ?: "·" }
    private fun drop(title: String, to: Int): List<Block> {
        val from = mixed.indexOfFirst { (it as? TaskRef)?.title == title }
        return BlockRuns.move(mixed, from, BlockRuns.slotAmong(mixed, from, to, isTask))
    }

    /**
     * The list shows a, b, c. Dragging c to the top reports 0 — and 0 in the file is above a note
     * that is not on screen, which is fine; dragging it to the *middle* reports 1, and 1 in the
     * file is between the note and a: c came back above a, not below it.
     */
    @Test
    fun `a drop lands among the shown lines where it was let go`() {
        assertEquals(listOf("c", "a", "b"), text(drop("c", 0)).filter { it != "·" })
        assertEquals(listOf("a", "c", "b"), text(drop("c", 1)).filter { it != "·" })
        assertEquals(listOf("b", "a", "c"), text(drop("a", 1)).filter { it != "·" })
        assertEquals(listOf("b", "c", "a"), text(drop("a", 2)).filter { it != "·" })
        assertEquals(listOf("b", "c", "a"), text(drop("a", 99)).filter { it != "·" })
    }

    /** Read as a file index, 1 is where a already is, and the drag wrote nothing. */
    @Test
    fun `a drop one row down is not mistaken for no move at all`() {
        assertEquals(listOf("·", "·", "b", "a", "c"), text(drop("a", 1)))
    }

    @Test
    fun `the lines that are not shown do not move`() {
        assertEquals(listOf("·", "c", "a", "·", "b"), text(drop("c", 0)))
    }

    @Test
    fun `when every line is shown the index means what it always did`() {
        for (from in tree.indices) for (to in -1..tree.size + 1) {
            assertEquals("from $from to $to", to.coerceIn(0, tree.size - 1),
                BlockRuns.slotAmong(tree, from, to) { true }.coerceIn(0, tree.size - 1))
        }
    }
}
