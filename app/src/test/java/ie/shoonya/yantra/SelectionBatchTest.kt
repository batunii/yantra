package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.format.TaskStatus
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

/**
 * A selection on a page — Delete, Done and Copy over several blocks at once.
 *
 * What these guard: every id is resolved against the page before anything changes (a block the
 * format does not name is known by its line number, so one-at-a-time would renumber the rest of
 * the selection), each page is written once, and sync is told once.
 */
class SelectionBatchTest {

    @get:Rule val tmp = TemporaryFolder()

    private val index = FileIndex()
    private var changes = 0

    private fun store(id: String = ""): WorkspaceStore =
        WorkspaceStore(tmp.newFolder(), id).also { it.scaffold("test", 1_787_000_000_000L) }

    private fun writer(store: WorkspaceStore) = WorkspaceWriter(store, index, "test", null) { changes++ }

    private fun page(store: WorkspaceStore, id: String) = PageCodec.decode(store.pageFile(id).readText())

    private fun shape(store: WorkspaceStore, id: String): List<String> = page(store, id).blocks.map { b ->
        "  ".repeat(b.indent) + when (b) {
            is TaskRef -> b.title
            is Prose -> b.text
            is Heading -> "# " + b.text
            else -> "·"
        }
    }

    // ---- delete ----

    @Test fun `positional ids are all resolved before any line goes`() = runBlocking {
        val store = store()
        val w = writer(store)
        val doc = w.createTopLevel(NodeType.LIST, "Doc")
        val ids = listOf("p0", "p1", "p2", "p3", "p4").map { w.addBlock(doc, NodeType.PARAGRAPH, it) }
        val rebuilds = index.rebuilds
        changes = 0

        // Deleting p1 first would make p3's line number name p4. Asked for out of order, too.
        assertEquals(2, w.removeLines(listOf(ids[3], ids[1])))

        assertEquals(listOf("p0", "p2", "p4"), shape(store, doc))
        assertEquals(1, changes)
        assertEquals(1, index.rebuilds - rebuilds)
    }

    @Test fun `what was indented under a deleted line stays, at a legal depth`() = runBlocking {
        val store = store()
        val w = writer(store)
        val list = w.createTopLevel(NodeType.LIST, "List")
        val a = w.addBlock(list, NodeType.TASK, "a")
        val a1 = w.addBlock(list, NodeType.TASK, "a1")
        val b = w.addBlock(list, NodeType.TASK, "b")
        w.editTask(a1) { it.copy(indent = 1) }
        w.addBlock(a, NodeType.PARAGRAPH, "a note inside a")
        assertTrue(store.pageFile(a).exists())

        w.removeLines(listOf(a, b))

        assertEquals(listOf("a1"), shape(store, list))
        // The task's own page is the task, and goes with it.
        assertFalse(store.pageFile(a).exists())
    }

    @Test fun `lines on two pages are one change`() = runBlocking {
        val store = store()
        val w = writer(store)
        val one = w.createTopLevel(NodeType.LIST, "One")
        val two = w.createTopLevel(NodeType.LIST, "Two")
        val x = w.addBlock(one, NodeType.TASK, "x")
        w.addBlock(one, NodeType.TASK, "keep")
        val y = w.addBlock(two, NodeType.TASK, "y")
        changes = 0

        assertEquals(2, w.removeLines(listOf(x, y, "no-such-id")))

        assertEquals(listOf("keep"), shape(store, one))
        assertTrue(shape(store, two).isEmpty())
        assertEquals(1, changes)
    }

    @Test fun `nothing to delete writes nothing`() = runBlocking {
        val store = store()
        val w = writer(store)
        w.createTopLevel(NodeType.LIST, "List")
        changes = 0
        assertEquals(0, w.removeLines(listOf("no-such-id")))
        assertEquals(0, w.removeLines(emptyList()))
        assertEquals(0, changes)
    }

    @Test fun `a sketch takes its strokes with it`() = runBlocking {
        val store = store()
        val w = writer(store)
        val doc = w.createTopLevel(NodeType.LIST, "Doc")
        val ink = w.addBlock(doc, NodeType.INK, "")
        store.writeInk(ink, listOf(byteArrayOf(1, 2, 3)))
        w.addBlock(doc, NodeType.PARAGRAPH, "after")

        w.removeLines(listOf(ink))

        assertFalse(store.inkFile(ink).exists())
        assertEquals(listOf("after"), shape(store, doc))
    }

    // ---- done ----

    @Test fun `done ticks the open tasks and passes over the rest`() = runBlocking {
        val store = store()
        val w = writer(store)
        val list = w.createTopLevel(NodeType.LIST, "List")
        val open = w.addBlock(list, NodeType.TASK, "open")
        val started = w.addBlock(list, NodeType.TASK, "started")
        val finished = w.addBlock(list, NodeType.TASK, "finished")
        val note = w.addBlock(list, NodeType.PARAGRAPH, "a note")
        val lastWeek = LocalDate.of(2026, 12, 1)
        w.editTask(started) { it.copy(status = TaskStatus.IN_PROGRESS, startedBy = listOf("sai")) }
        w.editTask(finished) { it.copy(status = TaskStatus.DONE, doneAt = lastWeek) }
        changes = 0

        val today = LocalDate.of(2026, 12, 20)
        assertEquals(2, w.completeTasks(listOf(open, started, finished, note), today))

        val tasks = page(store, list).blocks.filterIsInstance<TaskRef>().associateBy { it.title }
        assertEquals(TaskStatus.DONE, tasks.getValue("open").status)
        assertEquals(today, tasks.getValue("open").doneAt)
        assertEquals(TaskStatus.DONE, tasks.getValue("started").status)
        assertTrue(tasks.getValue("started").startedBy.isEmpty())
        // Finished last week stays finished last week.
        assertEquals(lastWeek, tasks.getValue("finished").doneAt)
        assertEquals("a note", (page(store, list).blocks[3] as Prose).text)
        assertEquals(1, changes)
    }

    // ---- text selected across blocks ----

    @Test fun `a text delete across blocks is one write, and takes a covered task's page`() = runBlocking {
        val store = store()
        val w = writer(store)
        val doc = w.createTopLevel(NodeType.LIST, "Doc")
        val p0 = w.addBlock(doc, NodeType.PARAGRAPH, "alpha beta")
        val task = w.addBlock(doc, NodeType.TASK, "covered")
        w.addBlock(task, NodeType.PARAGRAPH, "inside the task")
        val p2 = w.addBlock(doc, NodeType.PARAGRAPH, "gamma delta")
        w.addBlock(doc, NodeType.PARAGRAPH, "after")
        changes = 0

        // Positional ids at both ends; the middle task goes whole.
        assertTrue(w.editTextRange(p0, 6, p2, 6, WorkspaceWriter.RangeEdit.DELETE))

        assertEquals(listOf("alpha delta", "after"), shape(store, doc))
        assertFalse(store.pageFile(task).exists())
        assertEquals(1, changes)
    }

    @Test fun `a text highlight across blocks, and copy without ids`() = runBlocking {
        val store = store()
        val w = writer(store)
        val doc = w.createTopLevel(NodeType.LIST, "Doc")
        val p0 = w.addBlock(doc, NodeType.PARAGRAPH, "one two")
        w.addBlock(doc, NodeType.TASK, "a task")
        val p2 = w.addBlock(doc, NodeType.PARAGRAPH, "three four")

        val copied = w.copyTextRange(p0, 4, p2, 5)
        assertEquals("two\n\n- [ ] a task\n\nthree", copied)

        w.editTextRange(p0, 4, p2, 5, WorkspaceWriter.RangeEdit.HIGHLIGHT)
        assertEquals(listOf("one ==two==", "a task", "==three== four"), shape(store, doc))
        // An end on another page is not a range.
        val other = w.createTopLevel(NodeType.LIST, "Other")
        val x = w.addBlock(other, NodeType.PARAGRAPH, "x")
        assertFalse(w.editTextRange(p0, 0, x, 1, WorkspaceWriter.RangeEdit.DELETE))
    }

    // ---- copy ----

    @Test fun `copy is the file's own lines, in page order, without identities`() = runBlocking {
        val store = store()
        val w = writer(store)
        val doc = w.createTopLevel(NodeType.LIST, "Doc")
        val h = w.addBlock(doc, NodeType.HEADING, "Plan")
        val t = w.addBlock(doc, NodeType.TASK, "Call Bob")
        val n1 = w.addBlock(doc, NodeType.NUMBERED, "first")
        val n2 = w.addBlock(doc, NodeType.NUMBERED, "second")
        val ink = w.addBlock(doc, NodeType.INK, "")
        w.editTask(t) { it.copy(indent = 0, labels = listOf("phone")) }
        changes = 0

        // Ticked bottom-up; the clipboard reads top-down. The sketch is left out.
        val text = w.copyLines(listOf(n2, ink, t, h, n1))

        assertEquals("# Plan\n\n- [ ] Call Bob #phone\n1. first\n2. second", text)
        assertFalse(text.contains("^"))
        assertFalse(text.contains("by:"))
        assertEquals(0, changes)
    }

    @Test fun `copy sets lines flush left and keeps their shape below that`() = runBlocking {
        val store = store()
        val w = writer(store)
        val list = w.createTopLevel(NodeType.LIST, "List")
        w.addBlock(list, NodeType.TASK, "a")
        val a1 = w.addBlock(list, NodeType.TASK, "a1")
        val a2 = w.addBlock(list, NodeType.TASK, "a2")
        w.editTask(a1) { it.copy(indent = 1) }
        w.editTask(a2) { it.copy(indent = 2) }

        val lines = w.copyLines(listOf(a2, a1)).lines()

        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("- [ ] a1"))
        assertTrue(lines[1].startsWith(PageCodec.INDENT) && lines[1].endsWith("a2"))
        // Pasted back as a page body, it reads as the same two tasks, one under the other.
        val back = lines.map { PageCodec.decodeBlock(it) as TaskRef }
        assertEquals(listOf("a1" to 0, "a2" to 1), back.map { it.title to it.indent })
        assertNull(back.firstOrNull { it.id.isNotEmpty() })
    }
}
