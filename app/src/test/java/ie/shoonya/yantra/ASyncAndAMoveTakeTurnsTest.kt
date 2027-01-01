package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.sync.GitRepo
import ie.shoonya.yantra.data.sync.SyncEngine
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.CredentialsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

/**
 * A sync rewrites files and so does a move between workspaces, and neither may do it in the middle
 * of the other. The writer's lock and the sync's are different locks on purpose, so this is a third:
 * [WorkspaceStore.treeLock], which a sync holds for its file work and not for the network.
 *
 * The case: a line added on another device to the page of a task that is being moved. Pulled in
 * between the copy and the removal, it was on neither side afterwards.
 */
class ASyncAndAMoveTakeTurnsTest {

    @get:Rule val tmp = TemporaryFolder()

    private val branch = "yantra-tasks"
    private val index = FileIndex()
    private lateinit var a: WorkspaceStore
    private lateinit var b: WorkspaceStore
    private lateinit var wa: WorkspaceWriter
    private lateinit var wb: WorkspaceWriter
    private lateinit var theirs: GitRepo
    private lateinit var theirStore: WorkspaceStore

    private val at = Instant.ofEpochMilli(1_787_000_000_000L)

    /** Workspace A cloned on two devices, this one and "theirs"; B only here. */
    @Before fun setUp(): Unit = runBlocking {
        val origin = File(tmp.root, "origin.git")
        Git.init().setDirectory(origin).setBare(true).setInitialBranch(branch).call().close()

        theirStore = WorkspaceStore(File(tmp.root, "theirs"), "a").also { it.scaffold("A", at.toEpochMilli()) }
        theirStore.writePage(PageDoc("list", NodeType.LIST, null, "List", modifiedAt = at, device = null, blocks = listOf(TaskRef("task", "task"))))
        theirStore.writePage(PageDoc("task", NodeType.TASK, "list", null, modifiedAt = at, device = null, blocks = listOf(TaskRef("child", "child"))))
        theirs = GitRepo(theirStore.root, branch)
        theirs.init().use {
            theirs.addRemote(it, origin.toURI().toString())
            theirs.commitAll(it, "seed", "Yantra", "y@shoonya.ie")
            assertTrue(theirs.push(it, null).accepted)
        }

        a = WorkspaceStore(File(tmp.root, "a"), "a")
        GitRepo(a.root, branch).let { repo ->
            repo.init().use {
                repo.addRemote(it, origin.toURI().toString())
                repo.fetch(it, null)
                it.checkout().setCreateBranch(true).setName(branch).setStartPoint("origin/$branch").call()
            }
        }
        b = WorkspaceStore(File(tmp.root, "b"), "b").also { it.scaffold("B", at.toEpochMilli()) }
        b.writePage(PageDoc("to", NodeType.LIST, null, "To", modifiedAt = at, device = null, blocks = emptyList()))
        wa = WorkspaceWriter(a, index, "test", null)
        wb = WorkspaceWriter(b, index, "test", null)
        wa.reindex()
        wb.reindex()
    }

    private fun engine(repo: GitRepo = GitRepo(a.root, branch)) = SyncEngine(a, index::rebuild, repo, "here")

    private fun titles(s: WorkspaceStore, page: String): List<String> =
        s.pageFile(page).takeIf { it.exists() }?.let { f -> PageCodec.decode(f.readText()).blocks.map { (it as TaskRef).title } }.orEmpty()

    /** The other device adds a line to the task's page and pushes it. */
    private fun theyAdd(title: String) {
        val page = theirStore.readPage("task")!!
        theirStore.writePage(page.copy(blocks = page.blocks + TaskRef("late", title), modifiedAt = at.plusSeconds(60)))
        theirs.open().use {
            theirs.commitAll(it, "more", "Yantra", "y@shoonya.ie")
            assertTrue(theirs.push(it, null).accepted)
        }
    }

    @Test fun `a line pulled while its task is being moved is not deleted with the page`() = runBlocking {
        theyAdd("from the other device")

        lateinit var sync: kotlinx.coroutines.Deferred<ie.shoonya.yantra.data.sync.SyncResult>
        assertTrue(wa.moveLineTo(wb, "task", "to") {
            sync = async(Dispatchers.IO) { engine().sync() }
            delay(1_500)        // a local fetch and rebase take a fraction of this
            assertFalse("the sync waits for the move", sync.isCompleted)
            assertEquals("and has rewritten nothing", listOf("child"), titles(a, "task"))
        })
        val result = withTimeout(20_000) { sync.await() }

        assertTrue("${result.error}", result.ok)
        assertEquals(listOf("child"), titles(b, "task"))
        // An edit outlives a delete: the page comes back here with the line on it, for a person to
        // sort out. What matters is that it is somewhere.
        assertTrue("from the other device" in titles(a, "task") + titles(b, "task"))
    }

    @Test fun `a move waits for a sync that is rewriting files, and takes what it pulled`() = runBlocking {
        theyAdd("from the other device")
        val move = a.treeLock.withLock {
            val move = async(Dispatchers.IO) { wa.moveLineTo(wb, "task", "to") }
            delay(300)
            assertFalse("the move waits", move.isCompleted)
            assertEquals("and has copied nothing", emptyList<String>(), titles(b, "task"))
            // What a pull does, at the worst moment.
            theirStore.pageFile("task").copyTo(a.pageFile("task"), overwrite = true)
            move
        }

        assertTrue(withTimeout(20_000) { move.await() })
        assertEquals(listOf("child", "from the other device"), titles(b, "task"))
    }

    @Test fun `a move does not wait for the network, and a sync that stalls there commits it`() = runBlocking {
        theyAdd("from the other device")
        a.writePage(a.readPage("list")!!.copy(title = "Renamed here"))     // so there is something to rebase
        var fetches = 0
        val slow = object : GitRepo(a.root, branch) {
            override fun fetch(git: Git, creds: CredentialsProvider?) {
                super.fetch(git, creds)
                if (fetches++ > 0) return
                runBlocking { withTimeout(5_000) { assertTrue(wa.moveLineTo(wb, "task", "to")) } }
            }
        }

        val result = engine(slow).sync()

        assertTrue("${result.error}", result.ok)
        assertEquals("the first try got through", 1, fetches)
        assertEquals(listOf("task"), titles(b, "to"))
        assertEquals(emptyList<String>(), titles(a, "list"))
        GitRepo(a.root, branch).open().use { assertTrue("the move is committed", it.status().call().isClean) }
        assertTrue("from the other device" in titles(a, "task") + titles(b, "task"))
    }

    @Test fun `two stores on one directory share the lock`() {
        assertTrue(WorkspaceStore(a.root, "a").treeLock === a.treeLock)
        assertFalse(a.treeLock === b.treeLock)
    }
}
