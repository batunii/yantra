package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.SearchNode
import ie.shoonya.yantra.data.db.SearchTag
import ie.shoonya.yantra.data.search.SearchArchive
import ie.shoonya.yantra.data.search.SearchCorpus
import ie.shoonya.yantra.data.search.SearchEngine
import ie.shoonya.yantra.data.search.SearchState
import ie.shoonya.yantra.data.workspace.Manifest
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import ie.shoonya.yantra.ui.search.RecentSearches

/**
 * **What search finds is what the files say, after every change to them.**
 *
 * Search keeps no index of its own: it reads the rows the reconciler derives from a workspace and
 * cuts them into words. So "does it stay in step" is one question — do a changed file's rows change
 * what is found — and it is asked here against real files in a real workspace directory, through
 * the same reader the app indexes with.
 *
 * The one step not covered on the JVM is Room itself: these rows are handed over directly rather
 * than read back through `SearchDao`. That half is `SearchReadsTheIndexTest`, which needs a device.
 */
class SearchFollowsTheFilesTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var store: WorkspaceStore

    private val list = "11111111-0000-0000-0000-000000000001"
    private val task = "22222222-0000-0000-0000-000000000002"

    @Before fun setUp() {
        root = tmp.newFolder("ws")
        store = WorkspaceStore(root, "ws")
        store.writeManifest(Manifest(name = "Team", createdAt = 1_788_000_000_000L))
        root.resolve("pages").mkdirs()
    }

    private var stamp = 0

    /** Writes a page, each write a second later than the last so the store never trusts a stale parse. */
    private fun page(id: String, type: String, parent: String?, title: String?, vararg lines: String) {
        stamp++
        val head = buildString {
            append("---\nid: $id\ntype: $type\n")
            if (parent != null) append("parent: $parent\n")
            if (title != null) append("title: $title\n")
            append("modified_at: 2026-09-01T10:00:%02dZ\n---\n".format(stamp))
        }
        val file = root.resolve("pages/$id.md")
        file.writeText(head + lines.joinToString("\n") + "\n")
        file.setLastModified(1_788_000_000_000L + stamp * 1_000L)
    }

    /** The files, read the way the indexer reads them, and searched. */
    private fun find(query: String) = run {
        val index = WorkspaceReconciler.read(store, now = 1_788_000_000_000L)
        val names = index.labels.associate { it.id to it.name }
        val corpus = SearchCorpus.build(
            nodes = index.nodes.map {
                SearchNode(it.id, it.workspaceId, it.parentId, it.type, it.title, it.done, it.rank, it.updatedAt)
            },
            tags = index.nodeLabels.mapNotNull { l -> names[l.labelId]?.let { SearchTag(l.nodeId, it) } },
            archived = SearchArchive.read(store),
        )
        SearchEngine.search(corpus, query)
    }

    private fun ids(query: String) = find(query).hits.map { it.id }

    private fun seed() {
        page(list, "list", null, "Launch", "- [ ] Write the announcement ^$task #comms", "- [ ] Order cake")
        page(task, "task", list, null, "Draft goes to *Priya* first", "- mention the pricing change")
    }

    @Test fun `a workspace on disk is found by title, note and tag`() {
        seed()
        assertEquals(listOf(task), ids("announcement"))
        assertEquals(listOf(task), ids("priya"))
        assertEquals(listOf(task), ids("comms"))
        assertEquals(listOf(list), ids("launch"))
        assertEquals("mention the pricing change", find("pricing").hits.single().snippet!!.text)
    }

    @Test fun `renaming a task is reflected, and the old name is gone`() {
        seed()
        page(list, "list", null, "Launch", "- [ ] Publish the press release ^$task #comms", "- [ ] Order cake")
        assertEquals(emptyList<String>(), ids("announcement"))
        assertEquals(listOf(task), ids("press release"))
        // The note under it did not change and still finds it, under its new name.
        assertEquals("Publish the press release", find("priya").hits.single().title)
    }

    @Test fun `editing a note is reflected`() {
        seed()
        page(task, "task", list, null, "Draft goes to *Niamh* first", "- mention the pricing change")
        assertEquals(emptyList<String>(), ids("priya"))
        assertEquals(listOf(task), ids("niamh"))
    }

    @Test fun `deleting a line removes it from the results`() {
        seed()
        page(task, "task", list, null, "Draft goes to *Priya* first")
        assertEquals(emptyList<String>(), ids("pricing"))
        assertEquals(listOf(task), ids("priya"))
    }

    @Test fun `deleting a task removes it and everything under it`() {
        seed()
        page(list, "list", null, "Launch", "- [ ] Order cake")
        store.deletePage(task)
        assertEquals(emptyList<String>(), ids("announcement"))
        assertEquals(emptyList<String>(), ids("priya"))
        assertEquals(1, find("cake").total)
    }

    @Test fun `a task added by a pull is found without anything else being told`() {
        seed()
        // What a sync leaves behind: the file is simply different.
        page(list, "list", null, "Launch", "- [ ] Write the announcement ^$task #comms", "- [ ] Order cake", "- [ ] Book the venue")
        assertEquals(1, find("venue").total)
    }

    @Test fun `finishing a task moves it below the open ones`() {
        seed()
        page(list, "list", null, "Launch", "- [x] Write the announcement ^$task #comms done:2026-09-02", "- [ ] Order cake", "- [ ] Announcement banner")
        val hits = find("announcement").hits
        assertEquals(listOf(SearchState.OPEN, SearchState.DONE), hits.map { it.state })
        assertEquals(task, hits.last().id)
    }

    @Test fun `an archived task is still found, with its notes, and stops being found as open`() {
        seed()
        // What the archive sweep does, at the level of files: the line and the page both leave.
        store.writeArchivedLines(list, listOf("- [x] Write the announcement ^$task #comms done:2026-09-02"))
        store.moveToArchive(task)
        page(list, "list", null, "Launch", "- [ ] Order cake")

        val hit = find("announcement").hits.single()
        assertEquals(SearchState.ARCHIVED, hit.state)
        assertEquals(listOf("Launch"), hit.where(emptyMap()))
        val byNote = find("priya").hits.single()
        assertEquals(SearchState.ARCHIVED, byNote.state)
        assertNull(byNote.snippet!!.lineId)

        // And put back, it is an ordinary task again.
        store.restoreFromArchive(task)
        store.writeArchivedLines(list, emptyList())
        page(list, "list", null, "Launch", "- [x] Write the announcement ^$task #comms done:2026-09-02", "- [ ] Order cake")
        assertEquals(listOf(SearchState.DONE), find("priya").hits.map { it.state })
    }

    // ---- recent searches ----

    @Test fun `a repeated search moves to the front rather than appearing twice`() {
        var recent = emptyList<String>()
        listOf("budget", "passport", "Budget", "  ", "milk").forEach { recent = RecentSearches.remember(recent, it) }
        assertEquals(listOf("milk", "Budget", "passport"), recent)
    }

    @Test fun `only the last few searches are kept`() {
        var recent = emptyList<String>()
        (1..20).forEach { recent = RecentSearches.remember(recent, "q$it") }
        assertEquals(RecentSearches.KEPT, recent.size)
        assertEquals("q20", recent.first())
    }
}
