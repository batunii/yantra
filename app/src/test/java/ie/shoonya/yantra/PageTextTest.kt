package ie.shoonya.yantra

import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.InkRef
import ie.shoonya.yantra.data.format.Markdown
import ie.shoonya.yantra.data.format.PageText
import ie.shoonya.yantra.data.format.PageText.Point
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text selected across a page's blocks: Copy, Delete and the marks, on the blocks themselves. */
class PageTextTest {

    private fun texts(blocks: List<Block>) = blocks.map { PageText.textOf(it) ?: "[${it::class.simpleName}]" }

    // ---- slicing through marks ----

    @Test fun `a cut through a highlight closes and reopens it`() {
        val t = "foo ==bar baz== qux"
        assertEquals("foo ==ba==", PageText.slice(t, 0, 8))
        assertEquals("==r baz== qux", PageText.slice(t, 8, t.length))
        assertEquals("==ar baz==", PageText.slice(t, 7, 13))
    }

    @Test fun `markers stay against words, and a cut inside a marker moves to its edge`() {
        val t = "a <u>one two</u> b"
        // From inside "<u>" — the marker is either all in or all out.
        assertEquals("<u>one two</u> b", PageText.slice(t, 3, t.length))
        // Ending on the space after "one": the close goes before the space.
        assertEquals("<u>one</u> ", PageText.slice(t, 5, 9))
        // Nothing but a space inside the mark takes no markers.
        assertEquals(" ", PageText.slice(t, 8, 9))
    }

    @Test fun `nested marks reopen outermost first and close innermost first`() {
        val t = "==**ship it**=="
        assertEquals("==**p it**==", PageText.slice(t, 7, t.length))
        assertEquals("==**sh**==", PageText.slice(t, 0, 6))
    }

    // ---- delete ----

    @Test fun `delete within one block takes the words and keeps the mark whole`() {
        val blocks = listOf(Prose("keep ==this whole== line"))
        val out = PageText.delete(blocks, Point(0, 11), Point(0, 12)).blocks
        assertEquals(listOf("keep ==thiswhole== line"), texts(out))
    }

    @Test fun `delete across blocks joins the ends into the first`() {
        val blocks = listOf(Prose("alpha beta"), Heading("middle"), Prose("gamma delta"), Prose("after"))
        val r = PageText.delete(blocks, Point(0, 6), Point(2, 6))
        assertEquals(listOf("alpha delta", "after"), texts(r.blocks))
        assertTrue(r.blocks[0] is Prose)
        assertEquals(listOf("middle"), texts(r.removed))
    }

    @Test fun `delete from inside one highlight to inside another leaves one`() {
        val blocks = listOf(Prose("x ==one two=="), Prose("==three four== y"))
        val out = PageText.delete(blocks, Point(0, 7), Point(1, 6)).blocks
        // "x ==one" + "e four== y", the touching close and open cancelled.
        assertEquals(listOf("x ==onee four== y"), texts(out))
        // With a space left at the cut, the marks stay apart rather than swallow it.
        val spaced = PageText.delete(blocks, Point(0, 8), Point(1, 8)).blocks
        assertEquals(listOf("x ==one== ==four== y"), texts(spaced))
    }

    @Test fun `a cut through an underline into plain text closes it`() {
        val blocks = listOf(Prose("a <u>long phrase</u>"), Prose("plain end"))
        val out = PageText.delete(blocks, Point(0, 9), Point(1, 6)).blocks
        assertEquals(listOf("a <u>long</u>end"), texts(out))
    }

    @Test fun `selecting backwards is the same selection`() {
        val blocks = listOf(Prose("one two"), Prose("three four"))
        assertEquals(
            texts(PageText.delete(blocks, Point(0, 4), Point(1, 6)).blocks),
            texts(PageText.delete(blocks, Point(1, 6), Point(0, 4)).blocks),
        )
    }

    @Test fun `a task keeps its line, and goes only when its whole title is covered`() {
        val task = TaskRef(id = "t1", title = "Call Bob")
        val blocks = listOf(Prose("intro words"), task, Prose("outro"))
        // Into the task's title: trimmed, not joined, its id intact.
        val partly = PageText.delete(blocks, Point(0, 6), Point(1, 5))
        assertEquals(listOf("intro ", "Bob", "outro"), texts(partly.blocks))
        assertEquals("t1", (partly.blocks[1] as TaskRef).id)
        assertTrue(partly.removed.isEmpty())
        // Over the whole of it: the task goes, and is reported so its page goes with it.
        val whole = PageText.delete(blocks, Point(0, 6), Point(2, 0))
        assertEquals(listOf("intro outro"), texts(whole.blocks))
        assertEquals(listOf(task), whole.removed)
    }

    @Test fun `a sketch inside the selection goes whole`() {
        val ink = InkRef("ink1")
        val blocks = listOf(Prose("before it"), ink, Prose("after it"))
        val r = PageText.delete(blocks, Point(0, 7), Point(2, 6))
        assertEquals(listOf("before it"), texts(r.blocks))
        assertEquals(listOf<Block>(ink), r.removed)
    }

    // ---- copy ----

    @Test fun `copy keeps a block's kind from its start and gives words from mid-text`() {
        val blocks = listOf(Bullet("first item"), Heading("Title"), Bullet("second ==item=="))
        val out = PageText.copy(blocks, Point(0, 6), Point(2, 11))
        assertEquals(listOf("item", "Title", "second ==it=="), texts(out))
        assertTrue(out[0] is Prose)
        assertTrue(out[1] is Heading)
        assertTrue(out[2] is Bullet)
    }

    // ---- marks ----

    @Test fun `a mark across blocks goes on everywhere, then comes off everywhere`() {
        val blocks = listOf(Prose("one two"), TaskRef(id = "t", title = "a task"), Prose("three four"))
        val on = PageText.mark(blocks, Point(0, 4), Point(2, 5), Markdown.Kind.HIGHLIGHT)
        assertEquals(listOf("one ==two==", "a task", "==three== four"), texts(on))
        val off = PageText.mark(on, Point(0, 6), Point(2, 7), Markdown.Kind.HIGHLIGHT)
        assertEquals(listOf("one two", "a task", "three four"), texts(off))
    }

    @Test fun `a mixed selection is marked, not flipped block by block`() {
        val blocks = listOf(Prose("==lit== words"), Prose("plain words"))
        val out = PageText.mark(blocks, Point(0, 2), Point(1, 5), Markdown.Kind.HIGHLIGHT)
        assertEquals(listOf("==lit words==", "==plain== words"), texts(out))
    }
}
