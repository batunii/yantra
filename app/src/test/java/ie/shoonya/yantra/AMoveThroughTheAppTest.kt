package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.sync.GitRepo
import ie.shoonya.yantra.data.workspace.IndexPort
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import ie.shoonya.yantra.data.workspace.Workspaces
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/**
 * [Workspaces], which is what the screens call: which workspace a write or a move is sent to when
 * the index, holding one row per id, is the only thing that says.
 */
class AMoveThroughTheAppTest {

    @get:Rule val tmp = TemporaryFolder()

    private val files = FileIndex()
    /** Told what each question to the index was answered with. */
    @Volatile private var onAnswer: (String, NodeEntity?) -> Unit = { _, _ -> }
    private val index = object : IndexPort by files {
        override suspend fun node(id: String) = files.node(id).also { onAnswer(id, it) }
    }
    private val ws = Workspaces(index, "test")
    private val a: WorkspaceWriter get() = ws.writer("a")!!
    private val b: WorkspaceWriter get() = ws.writer("b")!!

    @Before fun setUp() {
        ws.open("a", File(tmp.root, "a"), "A")
        ws.open("b", File(tmp.root, "b"), "B")
    }

    private fun titles(id: String, page: String): List<String> =
        ws.store(id)!!.readPage(page)?.blocks.orEmpty().map { (it as TaskRef).title }

    @Test fun `a line added while its task is moving away lands where the task went`() = runBlocking {
        val from = a.createTopLevel(NodeType.LIST, "From")
        val to = b.createTopLevel(NodeType.LIST, "To")
        val task = a.addBlock(from, NodeType.TASK, "task")
        lateinit var late: Deferred<String>

        assertTrue(a.moveLineTo(b, task, to) {
            // Until it has been told which workspace, which is before it can wait for that one.
            val sentTo = CompletableDeferred<String?>()
            onAnswer = { id, row -> if (id == task) sentTo.complete(row?.workspaceId) }
            late = GlobalScope.async(Dispatchers.IO) { ws.addBlock(task, NodeType.TASK, "late") }
            assertEquals("so landing in the other takes asking again", "a", withTimeout(10_000) { sentTo.await() })
            onAnswer = { _, _ -> }
        })

        assertTrue(late.await().isNotEmpty())
        assertEquals(listOf("late"), titles("b", task))
        assertFalse(ws.store("a")!!.pageFile(task).exists())
    }

    @Test fun `a move that died half way is finished from the workspace the index shows it in`() = runBlocking {
        for (many in listOf(false, true)) {
            val from = a.createTopLevel(NodeType.LIST, "From")
            val to = b.createTopLevel(NodeType.LIST, "To")
            val task = a.addBlock(from, NodeType.TASK, "task")
            a.addBlock(task, NodeType.TASK, "child")
            suspend fun ask() = if (many) { ws.moveNodes(listOf(task), to); Unit } else ws.moveAcross(task, to)
            assertTrue(runCatching { a.moveLineTo(b, task, to) { error("killed") } }.isFailure)

            // Opened last, B has the row: the app shows the task where it was going, so asking is a
            // move within B. It changes nothing, and what is left in A is left.
            ws.reindexAll()
            assertEquals("b", index.node(task)?.workspaceId)
            ask()
            assertEquals(listOf("task") to listOf("task"), titles("a", from) to titles("b", to))

            // The next write in A brings its copy back into view, and then asking finishes it.
            a.addBlock(from, NodeType.TASK, "other")
            assertEquals("a", index.node(task)?.workspaceId)
            ask()
            assertEquals(listOf("other") to listOf("task"), titles("a", from) to titles("b", to))
            assertEquals(listOf("child"), titles("b", task))
            assertFalse(ws.store("a")!!.pageFile(task).exists())
        }
    }

    /** The same id with the same words is not proof that a move died: a shared file can name any id. */
    @Test fun `a move within one workspace leaves the same line in another alone`() = runBlocking {
        for (many in listOf(false, true)) {
            val inA = a.createTopLevel(NodeType.LIST, "In A")
            val from = b.createTopLevel(NodeType.LIST, "From")
            val to = b.createTopLevel(NodeType.LIST, "To")
            val task = b.addBlock(from, NodeType.TASK, "task")
            b.addBlock(task, NodeType.TASK, "child")
            a.editPage(inA) { it.copy(blocks = ws.store("b")!!.readPage(from)!!.blocks) }
            ws.store("a")!!.let { it.writePage(ws.store("b")!!.readPage(task)!!.copy(parent = inA)) }
            ws.reindexAll()
            assertEquals("b", index.node(task)?.workspaceId)

            if (many) assertEquals(1, ws.moveNodes(listOf(task), to)) else ws.moveAcross(task, to)

            assertEquals(listOf("task"), titles("b", to))
            assertEquals(listOf("task") to listOf("child"), titles("a", inA) to titles("a", task))
        }
    }

    @Test fun `opening a workspace an earlier build checked out flattens its links`() {
        val root = File(tmp.root, "c")
        WorkspaceStore(root, "c").scaffold("C", 1_787_000_000_000L)
        GitRepo(root, "yantra-tasks").init().close()
        val page = File(root, "pages/x.md").toPath()
        Files.createSymbolicLink(page, File("../../b/pages/private.md").toPath())

        ws.open("c", root, "C")

        assertFalse(Files.isSymbolicLink(page))
    }
}
