package ie.shoonya.yantra

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.repo.SearchRepository
import ie.shoonya.yantra.data.workspace.Indexer
import ie.shoonya.yantra.data.workspace.Workspaces
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * **Search through Room: what the writer writes is what is found.**
 *
 * `SearchFollowsTheFilesTest` covers files to rows to results on the JVM, and hands the rows over
 * itself. This is the remaining step — the rows read back through `SearchDao`, after real writes
 * through the real writer — and it is the only thing that exercises the query's own choices: which
 * node types it returns, that it crosses workspaces, that a tag arrives by name.
 */
@RunWith(AndroidJUnit4::class)
class SearchReadsTheIndexTest {

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var root: File
    private lateinit var db: AppDatabase
    private lateinit var workspaces: Workspaces
    private lateinit var search: SearchRepository

    @Before
    fun setUp() {
        root = File(ctx.cacheDir, "search-${System.nanoTime()}").apply { mkdirs() }
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        // No scope: every write rebuilds the index inline, so the rows are current on return.
        workspaces = Workspaces(db, Indexer(db), device = "test")
        workspaces.open("", File(root, "local"), "Personal")
        workspaces.open("w2", File(root, "w2"), "Team")
        search = SearchRepository(db, workspaces)
    }

    @After
    fun tearDown() {
        db.close()
        root.deleteRecursively()
    }

    private suspend fun ids(query: String): List<String> =
        search.search(search.corpus().first(), query).hits.map { it.id }

    @Test
    fun anEditAndADeleteAreBothReflected() = runBlocking {
        val writer = workspaces.writer("")!!
        val list = writer.createTopLevel(NodeType.LIST, "Launch")
        val task = writer.addBlock(list, NodeType.TASK, "Write the announcement")
        writer.addBlock(task, NodeType.PARAGRAPH, "Draft goes to Priya first")

        assertEquals(listOf(task), ids("announcement"))
        assertEquals("a note finds the task it is under", listOf(task), ids("priya"))

        writer.editTask(task) { it.copy(title = "Publish the press release", labels = listOf("comms")) }
        assertEquals(emptyList<String>(), ids("announcement"))
        assertEquals(listOf(task), ids("press"))
        assertEquals("a tag is read by name", listOf(task), ids("comms"))

        writer.removeBlock(task)
        assertEquals(emptyList<String>(), ids("press"))
        assertEquals(emptyList<String>(), ids("priya"))
    }

    @Test
    fun oneSearchCrossesEveryOpenWorkspace() = runBlocking {
        val home = workspaces.writer("")!!.let { w ->
            w.addBlock(w.createTopLevel(NodeType.LIST, "Home"), NodeType.TASK, "Renew passport")
        }
        val office = workspaces.writer("w2")!!.let { w ->
            w.addBlock(w.createTopLevel(NodeType.LIST, "Office"), NodeType.TASK, "Passport scan for HR")
        }
        assertEquals(setOf(home, office), ids("passport").toSet())
    }
}
