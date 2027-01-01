package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.workspace.IndexPort
import ie.shoonya.yantra.data.workspace.Manifest
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * A move to another workspace holds both workspaces from the first read to the last removal.
 *
 * It used to read the lines, copy them, and then pick them again to remove them, each step taking
 * and releasing its own workspace's lock. A widget or a second screen that wrote in between had its
 * write struck along with lines that had been copied before it landed — review finding H2, fixed on
 * iOS in fb17160. The first tests write **at that moment** (the `afterCopy` hook) and ask that the
 * write waited and that nothing anybody wrote is gone afterwards. A sync is kept out by a lock of
 * its own: see ASyncAndAMoveTakeTurnsTest. The rest are moves that stop half way.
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
            is Heading -> it.text
            is Bullet -> it.text
            else -> "·"
        }
    }

    /** Every line in both workspaces, whatever page it is on. */
    private fun everywhere(): List<String> = listOf(a, b).flatMap { s ->
        s.readPages().flatMap { p -> words(s, p.id).map { it.trim() } }
    }

    /**
     * Starts [write] on another thread, gives it a moment, and says it must still be waiting: a move
     * that holds the lock keeps it out until the move is over. (A very slow machine can only make
     * this pass when it should not, never fail when it should not.)
     */
    private suspend fun meanwhile(write: suspend () -> String): Deferred<String> {
        val job = GlobalScope.async(Dispatchers.IO) { write() }
        withTimeoutOrNull(300) { job.await() }
        assertFalse("a write landed in the middle of a move", job.isCompleted)
        return job
    }

    private fun bytes(store: WorkspaceStore): Map<String, String> =
        File(store.root, "pages").listFiles().orEmpty().filter { it.isFile }.associate { it.name to it.readText() }

    /** Makes the next write of `pages/<id>.md` throw, as a full disk would: its `.tmp` is taken. */
    private fun breakWritesOf(store: WorkspaceStore, id: String) = File(store.root, "pages/$id.md.tmp").mkdirs()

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
        assertEquals(listOf("child"), words(b, task))
        // The page is not here any more, and the add says so rather than starting a second one in
        // the workspace the task has left — a page with no line on any page, which nobody can open.
        assertEquals("the add reports that it did not land", "", lateId)
        assertFalse("no second page for the task where it used to be", a.pageFile(task).exists())
        // Asked again, as NodeRepository.create does, it goes where the task is now.
        assertEquals("b", index.node(task)?.workspaceId)
        assertTrue(wb.addBlock(task, NodeType.TASK, "late child").isNotEmpty())
        assertEquals(listOf("child", "late child"), words(b, task))
    }

    @Test fun `a line written to the destination in the middle of the move is kept`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        var late: Deferred<String>? = null

        assertEquals(1, wa.moveLinesTo(wb, listOf(task), to) {
            late = meanwhile { wb.addBlock(to, NodeType.TASK, "late") }
        })
        assertTrue(late!!.await().isNotEmpty())

        assertEquals(listOf("task", "late"), words(b, to))
    }

    @Test fun `a move within a workspace onto a list that has left it keeps the line`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        val inB = wb.createTopLevel(NodeType.LIST, "In B")
        // A task with no page of its own yet, which is the only kind a page is ever made for.
        val gone = wb.addBlock(inB, NodeType.TASK, "gone to B")

        assertEquals(0, wa.moveLines(listOf(task), gone))
        wa.reparent(task, gone)

        assertEquals(listOf("task"), words(a, from))
        assertFalse("no page for it here", a.pageFile(gone).exists())
    }

    // ---- a move that stops half way ----

    @Test fun `a move that cannot write its line takes back everything it copied`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        wb.addBlock(to, NodeType.TASK, "already here")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        val child = wa.addBlock(task, NodeType.TASK, "child")
        wa.addBlock(child, NodeType.TASK, "grandchild")
        val (inA, inB) = bytes(a) to bytes(b)
        breakWritesOf(b, to)

        assertTrue(runCatching { wa.moveLineTo(wb, task, to) }.isFailure)
        assertEquals("one line: the destination is as it was", inB, bytes(b))
        assertTrue(runCatching { wa.moveLinesTo(wb, listOf(task), to) }.isFailure)
        assertEquals("several: the destination is as it was", inB, bytes(b))

        assertEquals("and the source", inA, bytes(a))
    }

    @Test fun `a move that fails part-way through copying takes back what it had copied`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        val child = wa.addBlock(task, NodeType.TASK, "child")
        wa.addBlock(child, NodeType.TASK, "grandchild")
        val (inA, inB) = bytes(a) to bytes(b)
        breakWritesOf(b, child)     // the second file copied

        assertTrue(runCatching { wa.moveLineTo(wb, task, to) }.isFailure)
        assertTrue(runCatching { wa.moveLinesTo(wb, listOf(task), to) }.isFailure)

        assertEquals(inB, bytes(b))
        assertEquals(inA, bytes(a))
    }

    @Test fun `a move that fails after its line was written takes the line back`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        wb.addBlock(to, NodeType.TASK, "already here")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        wa.addBlock(task, NodeType.TASK, "child")
        // Its page is there from an earlier try, so the first write to fail is the one after the line.
        a.pageFile(task).copyTo(b.pageFile(task))
        val inB = bytes(b)
        breakWritesOf(b, task)

        assertTrue(runCatching { wa.moveLineTo(wb, task, to) }.isFailure)
        assertEquals(inB, bytes(b))
        assertTrue(runCatching { wa.moveLinesTo(wb, listOf(task), to) }.isFailure)
        assertEquals(inB, bytes(b))
        assertEquals(listOf("task"), words(a, from))
    }

    /**
     * The app dying between the two halves leaves both copies, on purpose. The index has one row for
     * an id and not one per workspace, so after that it names whichever was rebuilt last — and a
     * retry has to work either way.
     */
    private suspend fun dieHalfWay(nodeId: String, to: String, indexNames: String, many: Boolean = false) {
        val die: suspend () -> Unit = { error("killed") }
        assertTrue(runCatching {
            if (many) wa.moveLinesTo(wb, listOf(nodeId), to, afterCopy = die) else wa.moveLineTo(wb, nodeId, to, afterCopy = die)
        }.isFailure)
        rebuild(last = indexNames)
        assertEquals(indexNames, index.node(nodeId)?.workspaceId)
    }

    private suspend fun rebuild(last: String) {
        for (w in if (last == "b") listOf(wa, wb) else listOf(wb, wa)) w.reindex()
    }

    /** Asks for the move both ways, and says why each was refused. */
    private suspend fun refusals(nodeId: String, to: String): List<String> {
        val why = ArrayList<String>()
        assertFalse(wa.moveLineTo(wb, nodeId, to, onRefused = { why += it }))
        assertEquals(0, wa.moveLinesTo(wb, listOf(nodeId), to, onRefused = { why += it }))
        return why
    }

    @Test fun `a move that died half way is finished by asking again, with one line and not two`() = runBlocking {
        for (many in listOf(false, true)) for (indexNames in listOf("a", "b")) {
            val from = wa.createTopLevel(NodeType.LIST, "From")
            val to = wb.createTopLevel(NodeType.LIST, "To")
            val task = wa.addBlock(from, NodeType.TASK, "task")
            wa.addBlock(task, NodeType.TASK, "child")
            dieHalfWay(task, to, indexNames)
            assertEquals(listOf("task") to listOf("task"), words(a, from) to words(b, to))

            if (many) assertEquals(1, wa.moveLinesTo(wb, listOf(task), to)) else assertTrue(wa.moveLineTo(wb, task, to))

            assertEquals(emptyList<String>(), words(a, from))
            assertFalse(a.pageFile(task).exists())
            assertEquals("one line, not two", listOf("task"), words(b, to))
            assertEquals(listOf("child"), words(b, task))
            assertEquals("b", index.node(task)?.workspaceId)
        }
    }

    /** A task with a note and a picture indented under it, and the line after it. */
    private suspend fun taskWithNotes(from: String): String {
        val task = wa.addBlock(from, NodeType.TASK, "task")
        wa.addBlock(from, NodeType.PARAGRAPH, "a note", indent = 1)
        wa.writeImage("pic", byteArrayOf(1, 2))
        wa.addBlock(from, NodeType.IMAGE, "pic", indent = 1)
        wa.addBlock(from, NodeType.TASK, "stays")
        return task
    }

    @Test fun `what is under a task is not doubled by asking again`() = runBlocking {
        for (indexNames in listOf("a", "b")) {
            val from = wa.createTopLevel(NodeType.LIST, "From")
            val to = wb.createTopLevel(NodeType.LIST, "To")
            val task = taskWithNotes(from)
            dieHalfWay(task, to, indexNames, many = true)
            wb.addBlock(to, NodeType.TASK, "added in B since")
            rebuild(last = indexNames)

            assertEquals(1, wa.moveLinesTo(wb, listOf(task), to))

            assertEquals(listOf("task", "  a note", "  ·", "added in B since"), words(b, to))
            assertEquals(listOf("stays"), words(a, from))
            assertFalse(a.hasImage("pic"))
            assertTrue(b.hasImage("pic"))
            b.imageFile("pic").delete()
        }
    }

    @Test fun `what was put under a task since goes to it, and is not struck uncopied`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val task = taskWithNotes(from)
        dieHalfWay(task, to, "a", many = true)
        wa.addBlock(from, NodeType.PARAGRAPH, "a later note", afterId = task, indent = 1)
        wa.addBlock(from, NodeType.PARAGRAPH, "a note", afterId = task, indent = 1)     // said twice, so two
        wb.addBlock(to, NodeType.TASK, "added in B since")
        rebuild(last = "a")

        assertEquals(1, wa.moveLinesTo(wb, listOf(task), to))

        assertEquals(listOf("task", "  a note", "  ·", "  a later note", "  a note", "added in B since"), words(b, to))
        assertEquals(listOf("stays"), words(a, from))
    }

    @Test fun `lines with no id are not doubled by asking again`() = runBlocking {
        for (kind in listOf(NodeType.HEADING, NodeType.IMAGE)) {
            val from = wa.createTopLevel(NodeType.LIST, "From")
            val to = wb.createTopLevel(NodeType.LIST, "To")
            wa.writeImage("photo", byteArrayOf(1, 2))
            wa.addBlock(from, kind, "photo")
            if (kind == NodeType.HEADING) listOf("x", "y").forEach { wa.addBlock(from, NodeType.BULLET, it, indent = 1) }
            wb.addBlock(to, NodeType.TASK, "in B before")
            dieHalfWay("$from~0", to, "a", many = true)
            val after = words(b, to)

            assertEquals(1, wa.moveLinesTo(wb, listOf("$from~0"), to))

            assertEquals(after, words(b, to))
            assertEquals(emptyList<String>(), words(a, from))
            b.imageFile("photo").delete()
        }
    }

    /**
     * Nothing tells a line of words that a stopped move left there from one that was there before and
     * says the same, and the second is the common one. So it arrives: once more after a stop.
     */
    @Test fun `a single line of words arrives even where one says the same`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        wa.addBlock(from, NodeType.BULLET, "milk")
        wb.addBlock(to, NodeType.BULLET, "milk")

        assertEquals(1, wa.moveLinesTo(wb, listOf("$from~0"), to))

        assertEquals(listOf("milk", "milk"), words(b, to))
    }

    @Test fun `a copy edited since a move died half way is not overwritten by asking again`() = runBlocking {
        for (indexNames in listOf("a", "b")) {
            val from = wa.createTopLevel(NodeType.LIST, "From")
            val to = wb.createTopLevel(NodeType.LIST, "To")
            val task = wa.addBlock(from, NodeType.TASK, "task")
            wa.addBlock(task, NodeType.TASK, "child")
            dieHalfWay(task, to, "b")
            wb.editPage(task) { it.copy(blocks = it.blocks + Prose("written in B since")) }
            rebuild(last = indexNames)
            val (inA, inB) = bytes(a) to bytes(b)

            val why = refusals(task, to)

            assertEquals("$why", 2, why.count { "already has a different" in it })
            assertEquals("what was written in B is still there", inB, bytes(b))
            assertEquals("and A still has its own", inA, bytes(a))
        }
    }

    @Test fun `a shared line wearing the id of a page elsewhere cannot take that page over`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val mine = wb.createTopLevel(NodeType.LIST, "Mine")
        val private = wb.addBlock(mine, NodeType.TASK, "private")
        wb.addBlock(private, NodeType.TASK, "a note")
        // Written in A by whoever shares it: once with no page of its own, once with one.
        for (withPage in listOf(false, true)) for (id in listOf(private, mine)) for (indexNames in listOf("a", "b")) {
            wa.editPage(from) { it.copy(blocks = listOf(TaskRef(id, "theirs"))) }
            if (withPage) a.writePage(a.readPage(from)!!.copy(id = id, parent = from, blocks = listOf(Prose("theirs"))))
            rebuild(last = indexNames)
            val inB = bytes(b)

            val why = refusals(id, to)

            assertEquals("$why", 2, why.count { "already has a different" in it })
            assertEquals(inB, bytes(b))
            assertEquals(listOf("theirs"), words(a, from))
            a.pageFile(id).delete()
        }
    }

    @Test fun `a shared page calling itself another workspace's page does not write over it`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val mine = wb.createTopLevel(NodeType.LIST, "Mine")
        wb.addBlock(mine, NodeType.TASK, "private")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        // The file is the task's; the id written in it is not.
        File(a.root, "pages/$task.md").writeText("---\nid: $mine\ntype: task\n---\n- [ ] theirs ^t1\n")
        val inB = bytes(b)

        val why = refusals(task, to)

        assertEquals("$why", 2, why.count { "already has a different" in it })
        assertEquals("nor is there a second file claiming to be it", inB, bytes(b))
        assertEquals(listOf("task"), words(a, from))
    }

    // ---- a target that cannot take the line ----

    /** A page that was cut off or edited by hand: it reads, but not as the page it is the file of. */
    @Test fun `a line is not taken off its page for a target that does not read as itself`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        val brokenHere = wa.addBlock(from, NodeType.TASK, "broken")
        val listInB = wb.createTopLevel(NodeType.LIST, "In B")
        val brokenThere = wb.addBlock(listInB, NodeType.TASK, "broken too")
        for (text in listOf("- [ ] no frontmatter ^n1\n", "", "---\nid: somebody-else\ntype: task\n---\n")) {
            a.pageFile(brokenHere).writeText(text)
            b.pageFile(brokenThere).writeText(text)

            assertEquals(0, wa.moveLines(listOf(task), brokenHere))
            wa.reparent(task, brokenHere)
            val why = refusals(task, brokenThere)
            assertEquals("an add says it did not land", "", wa.addBlock(brokenHere, NodeType.TASK, "x"))

            assertEquals("$why", 2, why.count { "could not open" in it })
            assertEquals(listOf("task", "broken"), words(a, from))
            assertEquals("the file is left for a person to look at", listOf(text, text), listOf(a.pageFile(brokenHere).readText(), b.pageFile(brokenThere).readText()))
            assertFalse(a.pageFile("somebody-else").exists())
        }
    }

    @Test fun `a re-homed line is written where it is going before it is taken from where it was`() = runBlocking {
        val from = wa.createTopLevel(NodeType.LIST, "From")
        val to = wa.createTopLevel(NodeType.LIST, "To")
        val task = wa.addBlock(from, NodeType.TASK, "task")
        wa.addBlock(from, NodeType.TASK, "other")
        breakWritesOf(a, to)

        assertTrue(runCatching { wa.reparent(task, to) }.isFailure)
        assertEquals(listOf("task", "other"), words(a, from))

        File(a.root, "pages/$to.md.tmp").delete()
        wa.reparent(task, to)
        assertEquals(listOf("other") to listOf("task"), words(a, from) to words(a, to))
        // Onto the list it is already on: to the end of it, once.
        wa.addBlock(to, NodeType.TASK, "last")
        wa.reparent(task, to)
        assertEquals(listOf("last", "task"), words(a, to))
    }

    // ---- what happens after the files have moved ----

    /** Writers that count what they report, over an index whose rebuild of [failing] does [fault]. */
    private fun watched(said: MutableList<String>, failing: String, fault: suspend () -> Unit): Pair<WorkspaceWriter, WorkspaceWriter> {
        val port = object : IndexPort by index {
            override suspend fun rebuild(store: WorkspaceStore): List<String> {
                if (store.id == failing) fault()
                return index.rebuild(store)
            }
        }
        return WorkspaceWriter(a, port, "test", null) { said += "a" } to WorkspaceWriter(b, port, "test", null) { said += "b" }
    }

    @Test fun `leaving the screen once the files have moved still tells the index and the sync`() = runBlocking {
        for (many in listOf(false, true)) {
            val from = wa.createTopLevel(NodeType.LIST, "From")
            val to = wb.createTopLevel(NodeType.LIST, "To")
            val task = wa.addBlock(from, NodeType.TASK, "task")
            val said = ArrayList<String>()
            // A rebuild in Room is a suspension point, which is where a cancelled caller stops.
            val (va, vb) = watched(said, failing = "b") { yield() }

            val screen = launch(Dispatchers.IO) {
                val leave: suspend () -> Unit = { coroutineContext.job.cancel() }
                if (many) va.moveLinesTo(vb, listOf(task), to, afterCopy = leave) else va.moveLineTo(vb, task, to, afterCopy = leave)
            }
            screen.join()

            assertTrue(screen.isCancelled)
            assertEquals(listOf("task"), words(b, to))
            assertEquals(emptyList<String>(), words(a, from))
            assertEquals("the index has the task where it is", "b", index.node(task)?.workspaceId)
            assertEquals("both workspaces have a change to commit", listOf("a", "b"), said.sorted())
        }
    }

    @Test fun `an index that will not rebuild does not stop the other one, or the sync`() = runBlocking {
        for (many in listOf(false, true)) {
            val from = wa.createTopLevel(NodeType.LIST, "From")
            val to = wb.createTopLevel(NodeType.LIST, "To")
            val task = wa.addBlock(from, NodeType.TASK, "task")
            val said = ArrayList<String>()
            var broken = true
            val (va, vb) = watched(said, failing = "b") { if (broken) error("no such column") }

            // The files have moved by then, so that is what the caller is told.
            if (many) assertEquals(1, va.moveLinesTo(vb, listOf(task), to)) else assertTrue(va.moveLineTo(vb, task, to))

            assertTrue("A's index no longer has it", index.of("a").nodes.none { it.id == task })
            assertEquals(listOf("a", "b"), said.sorted())
            // And the rebuild is still owed, so leaving the app settles it.
            broken = false
            vb.flushIndex()
            assertEquals("b", index.node(task)?.workspaceId)
        }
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
