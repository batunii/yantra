package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * "I made a bunch of tasks in one list and then realised they should be a list of their own."
 *
 * Moving several at once is one operation and not several: each line takes what is indented under
 * it, they arrive in the order they were in, and every file involved is written once.
 */
class MoveSeveralAtOnceTest {

    @get:Rule val tmp = TemporaryFolder()

    private val index = FileIndex()
    private var changes = 0

    private fun store(id: String = ""): WorkspaceStore =
        WorkspaceStore(tmp.newFolder(), id).also { it.scaffold("test", 1_787_000_000_000L) }

    private fun writer(store: WorkspaceStore) = WorkspaceWriter(store, index, "test", null) { changes++ }

    private fun shape(store: WorkspaceStore, page: String): List<String> =
        PageCodec.decode(store.pageFile(page).readText()).blocks.map { "  ".repeat(it.indent) + ((it as? TaskRef)?.title ?: "·") }

    private fun parentOf(store: WorkspaceStore, page: String) =
        PageCodec.decode(store.pageFile(page).readText()).parent

    /** A list `a, a1 (under a), a2 (under a), b, c, c1 (under c), d` and an empty one beside it. */
    private class Fixture(val from: String, val to: String, val ids: Map<String, String>)

    private suspend fun fixture(w: WorkspaceWriter): Fixture {
        val from = w.createTopLevel(NodeType.LIST, "From")
        val to = w.createTopLevel(NodeType.LIST, "To")
        val ids = LinkedHashMap<String, String>()
        for (t in listOf("a", "a1", "a2", "b", "c", "c1", "d")) ids[t] = w.addBlock(from, NodeType.TASK, t)
        for (t in listOf("a1", "a2", "c1")) w.editTask(ids.getValue(t)) { it.copy(indent = 1) }
        return Fixture(from, to, ids)
    }

    @Test fun `each line takes what is under it, and they keep their order`() = runBlocking {
        val store = store()
        val w = writer(store)
        val f = fixture(w)
        w.addBlock(f.to, NodeType.TASK, "already here")

        // Asked for backwards, as a selection ticked from the bottom up would be.
        val moved = w.moveLines(listOf(f.ids.getValue("c"), f.ids.getValue("a")), f.to)

        assertEquals(2, moved)
        assertEquals(listOf("b", "d"), shape(store, f.from))
        assertEquals(listOf("already here", "a", "  a1", "  a2", "c", "  c1"), shape(store, f.to))
    }

    @Test fun `a subtask picked on its own arrives flush left`() = runBlocking {
        val store = store()
        val w = writer(store)
        val f = fixture(w)

        w.moveLines(listOf(f.ids.getValue("a2"), f.ids.getValue("d")), f.to)

        assertEquals(listOf("a", "  a1", "b", "c", "  c1"), shape(store, f.from))
        assertEquals(listOf("a2", "d"), shape(store, f.to))
    }

    @Test fun `a line picked along with the line it is under is moved once`() = runBlocking {
        val store = store()
        val w = writer(store)
        val f = fixture(w)

        w.moveLines(listOf(f.ids.getValue("a1"), f.ids.getValue("a")), f.to)

        assertEquals(listOf("a", "  a1", "  a2"), shape(store, f.to))
        assertEquals(listOf("b", "c", "  c1", "d"), shape(store, f.from))
    }

    /** The page a moved task owns has to say where it lives now, or the next reader calls it lost. */
    @Test fun `a task with notes takes them along, and the workspace reads clean afterwards`() = runBlocking {
        val store = store()
        val w = writer(store)
        val f = fixture(w)
        val a = f.ids.getValue("a")
        val a1 = f.ids.getValue("a1")
        w.addBlock(a, NodeType.PARAGRAPH, "a note in a")
        w.addBlock(a1, NodeType.PARAGRAPH, "a note in a1")
        val problemsBefore = WorkspaceReconciler.read(WorkspaceStore(store.root, store.id), now = 0L).problems

        w.moveLines(listOf(a), f.to)

        assertEquals(f.to, parentOf(store, a))
        assertEquals(f.to, parentOf(store, a1))
        val read = WorkspaceReconciler.read(WorkspaceStore(store.root, store.id), now = 0L)
        assertEquals(problemsBefore, read.problems)
        assertEquals(f.to, read.nodes.first { it.id == a }.parentId)
        assertEquals(listOf("a note in a"), read.nodes.filter { it.parentId == a }.map { it.title })
        assertEquals(1, read.nodes.count { it.id == a })
    }

    /** One write of each page, one rebuild, one thing for sync to commit — however many moved. */
    @Test fun `twenty tasks are one change`() = runBlocking {
        val store = store()
        val w = writer(store)
        val from = w.createTopLevel(NodeType.LIST, "From")
        val to = w.createTopLevel(NodeType.LIST, "To")
        val ids = List(20) { w.addBlock(from, NodeType.TASK, "t$it") }
        val rebuilds = index.rebuilds
        changes = 0
        val stampFrom = PageCodec.decode(store.pageFile(from).readText()).modifiedAt

        assertEquals(20, w.moveLines(ids, to))

        assertEquals(1, index.rebuilds - rebuilds)
        assertEquals(1, changes)
        assertEquals(List(20) { "t$it" }, shape(store, to))
        assertTrue(shape(store, from).isEmpty())
        assertTrue(PageCodec.decode(store.pageFile(from).readText()).modifiedAt >= stampFrom)
    }

    @Test fun `what is already there, or cannot go, is left alone`() = runBlocking {
        val store = store()
        val w = writer(store)
        val f = fixture(w)
        val here = w.addBlock(f.to, NodeType.TASK, "here")
        val inside = w.addBlock(f.ids.getValue("b"), NodeType.TASK, "inside b")
        changes = 0

        // Already on the destination; not a node at all; nothing asked for.
        assertEquals(0, w.moveLines(listOf(here, "no-such-id"), f.to))
        assertEquals(0, w.moveLines(emptyList(), f.to))
        assertEquals(0, changes)
        // b cannot be moved into a task that is inside b — but d, asked for with it, still goes.
        assertEquals(1, w.moveLines(listOf(f.ids.getValue("b"), f.ids.getValue("d")), inside))
        assertTrue("b" in shape(store, f.from))
        assertFalse("d" in shape(store, f.from))
    }

    @Test fun `lines from two pages arrive page by page`() = runBlocking {
        val store = store()
        val w = writer(store)
        val f = fixture(w)
        val other = w.createTopLevel(NodeType.LIST, "Other")
        val x = w.addBlock(other, NodeType.TASK, "x")
        val y = w.addBlock(other, NodeType.TASK, "y")

        w.moveLines(listOf(y, f.ids.getValue("d"), x, f.ids.getValue("b")), f.to)

        assertEquals(listOf("x", "y", "b", "d"), shape(store, f.to))
    }

    /** The other workspace's half: read, copy the files, put down, and only then remove. */
    @Test fun `to another workspace, the files go too and nothing is left behind`() = runBlocking {
        val here = store("")
        val there = store("93c907a5-4c1a-481f-9016-1a57e44b5ad4")
        val w = writer(here)
        val w2 = writer(there)
        val f = fixture(w)
        val to = w2.createTopLevel(NodeType.LIST, "There")
        val a = f.ids.getValue("a")
        val a1 = f.ids.getValue("a1")
        w.addBlock(a, NodeType.PARAGRAPH, "a note in a")
        w.addBlock(a1, NodeType.PARAGRAPH, "a note in a1")
        val ink = w.addBlock(a, NodeType.INK, "")
        here.writeInk(ink, listOf(byteArrayOf(1, 2, 3)))

        // What Workspaces.moveNodes does between two workspaces, step for step.
        val ids = listOf(a, f.ids.getValue("d"))
        val lines: List<Block> = w.peekLines(ids)
        lines.forEach { (it as? TaskRef)?.let { t -> there.adopt(here, t.id) } }
        w2.putLines(lines, to)
        assertEquals(2, w.dropLines(ids))

        assertEquals(listOf("b", "c", "  c1"), shape(here, f.from))
        assertEquals(listOf("a", "  a1", "  a2", "d"), shape(there, to))
        assertFalse(here.pageFile(a).exists())
        assertFalse(here.pageFile(a1).exists())
        assertFalse(here.inkFile(ink).exists())
        assertEquals(to, parentOf(there, a))
        assertEquals(to, parentOf(there, a1))
        assertEquals(listOf(listOf<Byte>(1, 2, 3)), there.readInk(ink).map { it.toList() })
        assertEquals(emptyList<String>(), WorkspaceReconciler.read(WorkspaceStore(there.root, there.id), now = 0L).problems)
        assertEquals(emptyList<String>(), WorkspaceReconciler.read(WorkspaceStore(here.root, here.id), now = 0L).problems)
    }
}
