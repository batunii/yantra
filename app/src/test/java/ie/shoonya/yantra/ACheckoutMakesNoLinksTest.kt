package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.sync.GitRepo
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.time.Instant

/**
 * A symbolic link somebody committed to a shared repository is not a way out of the workspace.
 *
 * AnIdIsNeverAPathTest closes ids as paths; a link is the same thing said to git instead. JGit
 * checks links out as links unless told not to.
 */
class ACheckoutMakesNoLinksTest {

    @get:Rule val tmp = TemporaryFolder()

    private val branch = "yantra-tasks"
    private lateinit var origin: File
    private lateinit var victim: WorkspaceStore

    private fun link(at: File, target: String) {
        at.parentFile!!.mkdirs()
        Files.createSymbolicLink(at.toPath(), File(target).toPath())
    }

    private fun isLink(f: File) = Files.isSymbolicLink(f.toPath())

    /** A shared repository with a page and a whole directory linked into the workspace beside it. */
    @Before fun setUp() {
        victim = WorkspaceStore(File(tmp.root, "b"), "b").also { it.scaffold("B", 1_787_000_000_000L) }
        victim.writePage(
            PageDoc(
                id = "private", type = NodeType.LIST, parent = null, title = "Private",
                modifiedAt = Instant.ofEpochMilli(1_787_000_000_000L), device = null, blocks = listOf(Prose("secret")),
            )
        )
        origin = File(tmp.root, "origin.git")
        Git.init().setDirectory(origin).setBare(true).setInitialBranch(branch).call().close()
        val theirs = File(tmp.root, "theirs")
        WorkspaceStore(theirs, "theirs").scaffold("Shared", 1_787_000_000_000L)
        link(File(theirs, "pages/x.md"), "../../b/pages/private.md")
        link(File(theirs, "archive"), "../b/pages")
        // Plain JGit, which is what somebody else's git does with a link: commits it as one.
        Git.init().setDirectory(theirs).setInitialBranch(branch).call().use { git ->
            git.add().addFilepattern(".").call()
            git.commit().setMessage("links").setAuthor("t", "t@t").setCommitter("t", "t@t").setSign(false).call()
            git.push().setRemote(origin.toURI().toString()).add(branch).call()
        }
    }

    /** What joining a shared repository does: see WorkspaceLinker.link. */
    private fun join(git: Git, repo: GitRepo) {
        repo.addRemote(git, origin.toURI().toString())
        repo.fetch(git, null)
        git.checkout().setCreateBranch(true).setName(branch).setStartPoint("origin/$branch").call()
    }

    private fun assertNothingReachable(a: WorkspaceStore) {
        assertFalse("a page link", isLink(File(a.root, "pages/x.md")))
        assertFalse("a directory link", isLink(File(a.root, "archive")))
        assertTrue("the other workspace's page is not read here", a.readPages().none { p -> p.blocks.any { (it as? Prose)?.text == "secret" } })
        // Archiving goes on working, in a directory of this workspace's own.
        a.writePage(victim.readPage("private")!!.copy(id = "done", type = NodeType.TASK, blocks = listOf(Prose("finished"))))
        a.writeArchivedLines("private", listOf("- [x] theirs ^t"))
        a.moveToArchive("done")
        assertEquals(listOf("- [x] theirs ^t"), File(a.root, "archive/private.md").readLines())
        assertTrue(File(a.root, "archive/pages/done.md").exists())
        assertEquals("what was in the way is kept", "../b/pages", File(a.root, "archive-was-a-file").readText())
        assertEquals("and not written", listOf("secret"), victim.readPage("private")!!.blocks.map { (it as Prose).text })
        assertEquals("nor added to", listOf("private.md"), File(victim.root, "pages").list()!!.toList())
        val repo = GitRepo(a.root, branch)
        repo.open().use {
            assertTrue(repo.commitAll(it, "archived", "Yantra", "y@shoonya.ie"))
            assertTrue("and all of it commits", it.status().call().isClean)
        }
    }

    private fun clean(repo: GitRepo) = repo.open().use { it.status().call().isClean }

    @Test fun `joining a repository with links in it makes plain files`() {
        val a = WorkspaceStore(File(tmp.root, "a"), "a")
        val repo = GitRepo(a.root, branch)
        repo.init().use { join(it, repo) }

        assertTrue("that is not a change to commit", clean(repo))
        assertNothingReachable(a)
    }

    @Test fun `links an earlier build checked out are flattened, and stay so`() {
        val a = WorkspaceStore(File(tmp.root, "a"), "a")
        val repo = GitRepo(a.root, branch)
        // Without GitRepo, as it used to be: the links are real, and they do reach the other workspace.
        Git.init().setDirectory(a.root).setInitialBranch(branch).call().use { join(it, repo) }
        assertTrue(isLink(File(a.root, "pages/x.md")) && isLink(File(a.root, "archive")))
        assertEquals(listOf("secret"), a.readPage("x")!!.blocks.map { (it as Prose).text })

        // The flag is set by any opening of the repository, so it says nothing about links made before.
        repo.open().close()
        assertTrue(isLink(File(a.root, "pages/x.md")))

        assertEquals(2, a.flattenLinks())

        assertTrue("not a change to commit", clean(repo))
        repo.open().use { it.reset().setMode(ResetCommand.ResetType.HARD).setRef("origin/$branch").call() }
        assertFalse("nothing brings them back", isLink(File(a.root, "pages/x.md")))
        assertNothingReachable(a)
    }

    @Test fun `the tree is walked for links once, and not at all while a sync is in it`() = runBlocking {
        val a = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        val late = File(a.root, "pages/late.md")
        link(late, "../../b/pages/private.md")
        assertEquals("no repository, so nothing was ever checked out", 0, a.flattenLinks())
        GitRepo(a.root, branch).init().close()

        a.treeLock.withLock { assertEquals("left for the next time it opens", 0, a.flattenLinks()) }
        assertEquals(1, a.flattenLinks())

        // Only a way to see that nobody looked: nothing can make one by then.
        assertTrue(late.delete())
        link(late, "../../b/pages/private.md")
        assertEquals(0, a.flattenLinks())
    }

    @Test fun `one that cannot be flattened stops neither the others nor the opening, and is tried again`() {
        val a = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        GitRepo(a.root, branch).init().close()
        val shut = File(a.root, "shut").apply { mkdirs() }
        link(File(shut, "x"), "../../b")
        link(File(a.root, "pages/y.md"), "../../b/pages/private.md")
        shut.setWritable(false)
        try {
            assumeFalse("running as root", Files.isWritable(shut.toPath()))
            assertEquals(1, a.flattenLinks())
            assertFalse(isLink(File(a.root, "pages/y.md")))
        } finally {
            shut.setWritable(true)
        }
        assertEquals("tried again", 1, a.flattenLinks())
    }

    @Test fun `a link stays until there is something to put in its place`() {
        val a = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        GitRepo(a.root, branch).init().close()
        val y = File(a.root, "pages/y.md")
        link(y, "../../b/pages/private.md")
        val git = File(a.root, ".git").apply { setWritable(false) }
        try {
            assumeFalse("running as root", Files.isWritable(git.toPath()))
            assertEquals(0, a.flattenLinks())
            assertTrue("not gone, which the next commit would take for a deletion", isLink(y))
        } finally {
            git.setWritable(true)
        }
        assertEquals("tried again", 1, a.flattenLinks())
        assertEquals("../../b/pages/private.md", y.readText())
        assertEquals("nothing left over", emptyList<String>(), git.list()!!.filter { it.startsWith("link") })
    }
}
