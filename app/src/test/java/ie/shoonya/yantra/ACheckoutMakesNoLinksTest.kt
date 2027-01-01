package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.sync.GitRepo
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        runCatching { a.writeArchivedLines("private", listOf("- [x] theirs ^t")) }
        assertEquals("and not written", listOf("secret"), victim.readPage("private")!!.blocks.map { (it as Prose).text })
    }

    @Test fun `joining a repository with links in it makes plain files`() {
        val a = WorkspaceStore(File(tmp.root, "a"), "a")
        val repo = GitRepo(a.root, branch)
        repo.init().use { join(it, repo) }

        assertNothingReachable(a)
        repo.open().use { assertTrue("and that is not a change to commit", it.status().call().isClean) }
    }

    @Test fun `links an earlier build checked out are flattened, and stay so`() {
        val a = WorkspaceStore(File(tmp.root, "a"), "a")
        val repo = GitRepo(a.root, branch)
        // Without GitRepo, as it used to be: the links are real, and they do reach the other workspace.
        Git.init().setDirectory(a.root).setInitialBranch(branch).call().use { join(it, repo) }
        assertTrue(isLink(File(a.root, "pages/x.md")) && isLink(File(a.root, "archive")))
        assertEquals(listOf("secret"), a.readPage("x")!!.blocks.map { (it as Prose).text })

        assertEquals(2, a.flattenLinks())

        assertNothingReachable(a)
        assertEquals("what a link pointed at is untouched", listOf("private.md"), File(victim.root, "pages").list()!!.toList())
        repo.open().use { git ->
            assertTrue("not a change to commit", git.status().call().isClean)
            git.reset().setMode(ResetCommand.ResetType.HARD).setRef("origin/$branch").call()
        }
        assertEquals("nothing brings them back", 0, a.flattenLinks())
    }
}
