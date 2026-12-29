package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.workspace.Manifest
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * A move to another workspace holds both workspaces from the first read to the last removal.
 *
 * It used to read the lines, copy them, and then pick them again to remove them, each step taking
 * and releasing its own workspace's lock. A sync, a widget or a second screen that wrote in
 * between had its write struck along with lines that had been copied before it landed — review
 * finding H2, fixed on iOS in fb17160. Each test writes into the source **at that moment** (the
 * `afterCopy` hook) and asks that nothing anybody wrote is gone afterwards.
 */
class AMoveAcrossWorkspacesHoldsBothTest {

    @get:Rule val tmp = TemporaryFolder()

    /** One index over both, as Room is one database over every workspace in the app. */
    private val index = FileIndex()
    private lateinit var a: WorkspaceStore
    private lateinit var b: WorkspaceStore
    private lateinit var wa: WorkspaceWriter
    private lateinit var wb: WorkspaceWriter

    @Before fun setUp() {
        a = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        b = WorkspaceStore(File(tmp.root, "b"), "b").also { it.scaffold("B", 1_787_000_000_000L) }
        wa = WorkspaceWriter(a, index, "test", null)
        wb = WorkspaceWriter(b, index, "test", null)
    }

    private fun blocks(store: WorkspaceStore, page: String): List<Block> =
        store.pageFile(page).takeIf { it.exists() }?.let { PageCodec.decode(it.readText()).blocks }.orEmpty()

    private fun words(store: WorkspaceStore, page: String): List<String> = blocks(store, page).map {
        "  ".repeat(it.indent) + when (it) {
            is TaskRef -> it.title
            is Prose -> it.text
            else -> "·"
        }
    }

    /** Every line in both workspaces, whatever page it is on. */
    private fun everywhere(): List<String> = listOf(a, b).flatMap { s ->
        s.readPages().flatMap { p -> words(s, p.id).map { it.trim() } }
    }

    /**
     * Starts [write] on another thread and gives it a moment. A move that holds the lock makes it
     * wait until the move is over; one that does not lets it land in the middle.
     */
    private suspend fun meanwhile(write: suspend () -> String): Deferred<String> = coroutineScope {
        val job = kotlinx.coroutines.GlobalScope.async(Dispatchers.IO) { write() }
        withTimeoutOrNull(300) { job.await() }
        job
    }

    @Test fun `a subtask added under a moving line in the middle of the move is not struck`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val first = wa.addBlock(from, NodeType.TASK, "a")
        wa.addBlock(from, NodeType.TASK, "b")
        var late: Deferred<String>? = null

        val moved = wa.moveLinesTo(wb, listOf(first), to) {
            late = meanwhile { wa.addBlock(from, NodeType.TASK, "late", afterId = first, indent = 1) }
        }
        val lateId = late!!.await()

        assertEquals(1, moved)
        assertEquals(listOf("a"), words(b, to))
        assertTrue("an add that reported success is somewhere: ${everywhere()}", lateId.isEmpty() || "late" in everywhere())
        assertTrue("b stays", "b" in words(a, from))
    }

    @Test fun `a line known by its number is the line removed, even if another arrives above it`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        wa.addBlock(from, NodeType.PARAGRAPH, "n0")
        val n1 = wa.addBlock(from, NodeType.PARAGRAPH, "n1")
        assertEquals("$from~1", n1)
        var late: Deferred<String>? = null

        wa.moveLinesTo(wb, listOf(n1), to) {
            late = meanwhile {
                val added = wa.addBlock(from, NodeType.PARAGRAPH, "new")
                wa.moveBlock(added, 0)
                added
            }
        }
        late!!.await()

        assertEquals(listOf("n1"), words(b, to))
        assertTrue("n0 is somewhere: ${everywhere()}", "n0" in everywhere())
        assertTrue("new is somewhere: ${everywhere()}", "new" in everywhere())
        assertFalse("n1 moved, not copied", "n1" in words(a, from))
    }

    @Test fun `a line written onto a moving task's own page in the middle of the move is not deleted`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        wa.addBlock(task, NodeType.TASK, "child")
        var late: Deferred<String>? = null

        assertTrue(wa.moveLineTo(wb, task, to) {
            late = meanwhile { wa.addBlock(task, NodeType.TASK, "late child") }
        })
        val lateId = late!!.await()

        assertEquals(listOf("task"), words(b, to))
        assertEquals(listOf("child"), words(b, task).take(1))
        assertTrue("an add that reported success is somewhere: ${everywhere()}", lateId.isEmpty() || "late child" in everywhere())
    }

    @Test fun `a destination that is not there is found out before anything is copied or removed`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        wa.addBlock(task, NodeType.TASK, "child")
        val other = wa.addBlock(from, NodeType.TASK, "other")

        assertEquals(0, wa.moveLinesTo(wb, listOf(task), "no-such-list"))
        assertFalse(wa.moveLineTo(wb, other, "no-such-list"))

        assertEquals(listOf("task", "other"), words(a, from))
        assertEquals(listOf("child"), words(a, task))
        assertFalse("no copy left behind in the other workspace", b.pageFile(task).exists())
    }

    @Test fun `a destination this build may not write is refused, and the source keeps its lines`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        val other = wa.addBlock(from, NodeType.TASK, "other")
        b.writeManifest(Manifest(formatVersion = WorkspaceStore.FORMAT_VERSION + 1, name = "B", createdAt = 0L))
        assertTrue(b.isAhead)

        assertEquals(0, wa.moveLinesTo(wb, listOf(task), to))
        assertFalse(wa.moveLineTo(wb, other, to))

        assertEquals(listOf("task", "other"), words(a, from))
    }

    @Test fun `two moves in opposite directions at once both finish`() = runBlocking {
        val inA = wa.createTopLevel(NodeType.LIST, "In A")
        val inB = wb.createTopLevel(NodeType.LIST, "In B")
        val fromA = (1..10).map { wa.addBlock(inA, NodeType.TASK, "a$it") }
        val fromB = (1..10).map { wb.addBlock(inB, NodeType.TASK, "b$it") }

        withTimeout(20_000) {
            (0 until 10).flatMap { i ->
                listOf(
                    async(Dispatchers.IO) { wa.moveLineTo(wb, fromA[i], inB) },
                    async(Dispatchers.IO) { wb.moveLinesTo(wa, listOf(fromB[i]), inA) },
                )
            }.awaitAll()
        }

        assertEquals((1..10).map { "b$it" }.toSet(), words(a, inA).toSet())
        assertEquals((1..10).map { "a$it" }.toSet(), words(b, inB).toSet())
    }
}
