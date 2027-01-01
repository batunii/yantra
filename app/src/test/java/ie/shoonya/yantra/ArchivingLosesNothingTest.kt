package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.EventRef
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.format.TaskStatus
import ie.shoonya.yantra.data.workspace.IndexPort
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

/**
 * The archive is the one thing that takes lines off a page without anybody asking at that moment: it
 * runs on launch and once a day. So whatever it takes has to be in the archive, whatever it does not
 * archive has to stay, and a sweep or a putting back that stops anywhere has to be one that can be
 * run again.
 */
class ArchivingLosesNothingTest {

    @get:Rule val tmp = TemporaryFolder()

    private val index = FileIndex()
    private lateinit var s: WorkspaceStore
    private lateinit var w: WorkspaceWriter
    private val long = LocalDate.parse("2026-01-01")
    private val before = LocalDate.parse("2026-06-01")

    @Before fun setUp() {
        s = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        w = WorkspaceWriter(s, index, "test", null)
    }

    private fun words(file: File): List<String> =
        file.takeIf { it.exists() }?.let { PageCodec.decode(it.readText()).blocks }.orEmpty().map(::word)

    private fun word(b: Block) = when (b) {
        is TaskRef -> b.title
        is Prose -> b.text
        else -> "·"
    }

    private fun live(page: String) = words(s.pageFile(page))
    private fun archived(page: String) = s.readArchivedLines(page).map { word(PageCodec.decodeBlock(it)) }

    /** A page as somebody else's editor would leave it. */
    private suspend fun byHand(id: String, type: String, parent: String?, vararg lines: String) {
        s.pageFile(id).writeText(
            listOf("---", "id: $id", "type: $type", parent?.let { "parent: $it" } ?: "title: List", "modified: 2026-12-01T00:00:00Z", "---", "")
                .plus(lines).joinToString("\n") + "\n"
        )
        w.reindex()
    }

    private suspend fun list() = w.createTopLevel(NodeType.LIST, "List")

    /**
     * A task finished long ago. What is on its page is ticked with no day, which is the one kind of
     * line that neither keeps the task on its list nor is archived off its page by itself.
     */
    private suspend fun finished(list: String, title: String, vararg notes: String): String {
        val id = w.addBlock(list, NodeType.TASK, title)
        notes.forEach { note ->
            val line = w.addBlock(id, NodeType.TASK, note)
            w.editTask(line) { it.copy(status = TaskStatus.DONE, doneAt = null) }
        }
        w.completeTasks(listOf(id), today = long)
        return id
    }

    /** Two finished lines that say the same, and one that does not, as typed into the file. */
    private val typed = listOf("by hand", "by hand", "by hand too")
    private suspend fun typedOn(list: String) =
        w.editPage(list) { p -> p.copy(blocks = p.blocks + typed.map { TaskRef("", it, TaskStatus.DONE, doneAt = long) }) }

    /** Makes the next write of [file] throw, as a full disk would: its `.tmp` is taken. */
    private fun broken(file: File) = File(file.parentFile, file.name + ".tmp").also { assertTrue(it.mkdirs()) }

    private suspend fun fails(what: suspend () -> Unit) = assertTrue("it says so", runCatching { what() }.isFailure)

    // ---- what goes is what was archived ----

    @Test fun `a hand-written line ticked in the app is archived alone, not with every other one`() = runBlocking {
        byHand("list", NodeType.LIST, null, "- [ ] buy milk", "- [ ] call the bank", "- [ ] book the venue")
        assertEquals(1, w.completeTasks(listOf("list~1"), today = long))
        assertTrue("ticking gives it no id", s.readPage("list")!!.blocks.all { (it as TaskRef).id.isEmpty() })

        assertEquals(1, w.archiveFinished(before))

        assertEquals(listOf("buy milk", "book the venue"), live("list"))
        assertEquals(listOf("call the bank"), archived("list"))
    }

    @Test fun `an open line copied from a finished one stays, and so does the page they share`() = runBlocking {
        byHand("list", NodeType.LIST, null, "- [x] water the plants ^plants done:2026-01-01", "- [ ] water them again ^plants")
        byHand("plants", NodeType.TASK, "list", "- [x] which ones ^n")

        byHand("other", NodeType.LIST, null, "- [x] feed the cat ^cat done:2026-01-01")
        byHand("third", NodeType.LIST, null, "- [ ] feed her again ^cat")
        byHand("cat", NodeType.TASK, "other", "- [x] half a tin ^m")

        w.archiveFinished(before)

        assertTrue("water them again" in live("list"))
        assertEquals(listOf("which ones"), live("plants"))
        assertEquals("the other line may be on another page", listOf("half a tin"), live("cat"))
    }

    @Test fun `a hand-written line with open work under it stays`() = runBlocking {
        byHand("list", NodeType.LIST, null, "- [ ] move house")
        assertTrue(w.addBlock("list~0", NodeType.TASK, "pack").isNotEmpty())
        w.completeTasks(listOf("list~0"), today = long)

        assertEquals(0, w.archiveFinished(before))
        assertEquals(listOf("move house"), live("list"))
    }

    @Test fun `a finished subtask goes with its task and leaves no page behind`() = runBlocking {
        // Whichever page the sweep comes to first.
        listOf("a" to "b", "d" to "c").forEach { (list, task) ->
            byHand(list, NodeType.LIST, null, "- [x] task ^$task done:2026-01-01")
            byHand(task, NodeType.TASK, list, "- [x] a note ^note-$task", "- [x] subtask ^sub-$task done:2026-01-01")

            w.archiveFinished(before)

            assertEquals("the list is $list", emptyList<String>(), live(list))
            assertFalse("the task's page is not written again once it has gone", s.pageFile(task).exists())
            assertTrue("a note" in words(s.archivedPageFile(task)))
            assertEquals(listOf("subtask"), (words(s.archivedPageFile(task)) + archived(task)).filter { it == "subtask" })
        }
    }

    // ---- a sweep that stops ----

    @Test fun `a full disk at any step of the sweep loses nothing, and the next sweep finishes it`() = runBlocking {
        listOf("the archive", "the page", "the task's page").forEach { step ->
            val list = list()
            val task = finished(list, "done", "its note")
            w.addBlock(list, NodeType.TASK, "open")
            typedOn(list)
            val stuck = broken(when (step) {
                "the archive" -> s.archiveFile(list).also { it.parentFile!!.mkdirs() }
                "the page" -> s.pageFile(list)
                else -> s.archivedPageFile(task).also { it.parentFile!!.mkdirs() }
            })

            fails { w.archiveFinished(before) }

            assertTrue("$step: the line is somewhere", "done" in live(list) + archived(list))
            assertTrue("$step: a line still on its list keeps its page", "done" !in live(list) || s.pageFile(task).exists())
            assertEquals("$step: the note is somewhere", listOf("its note"), live(task).ifEmpty { words(s.archivedPageFile(task)) })
            assertEquals("$step: the index says what the files do", "done" in live(list), index.children(list).any { it.title == "done" })

            stuck.delete()
            w.archiveFinished(before)

            assertEquals(step, listOf("open"), live(list))
            assertEquals("$step: once, not twice", listOf("done") + typed, archived(list))
            assertFalse("$step: no page left with no line", s.pageFile(task).exists())
            assertEquals(step, listOf("its note"), words(s.archivedPageFile(task)))
        }
    }

    @Test fun `a page with no line that has open work on it is not swept away after its line`() = runBlocking {
        val list = list()
        val task = finished(list, "done")
        w.archiveFinished(before)
        // It was only a line here. Another device wrote on it meanwhile, and a sync brings the page.
        byHand(task, NodeType.TASK, list, "- [ ] one more thing ^more")

        w.archiveFinished(before)

        assertEquals(listOf("one more thing"), live(task))
    }

    @Test fun `a sweep that stopped tells the sync what it wrote, and the caller why it stopped`() = runBlocking {
        var said = 0
        var indexBroken = true
        val port = object : IndexPort by index {
            override suspend fun rebuild(store: WorkspaceStore): List<String> =
                if (indexBroken) error("no such column") else index.rebuild(store)
        }
        val list = list()
        finished(list, "done")
        val stuck = broken(s.pageFile(list))
        val watched = WorkspaceWriter(s, port, "test", null) { said++ }

        val why = runCatching { watched.archiveFinished(before) }.exceptionOrNull()!!

        assertEquals("the archive has a line to commit", 1, said)
        assertFalse("what stopped it is the write, not the index: $why", why.message == "no such column")
        assertEquals(listOf("no such column"), why.suppressed.map { it.message })
        stuck.delete()
        indexBroken = false
        assertEquals(1, watched.archiveFinished(before))
    }

    @Test fun `a task whose older notes are in the archive is not archived over them`() = runBlocking {
        val list = list()
        val task = finished(list, "done", "newer")
        s.archivedPageFile(task).also { it.parentFile!!.mkdirs() }
            .writeText(s.pageFile(task).readText().replace("newer", "older"))

        assertEquals(1, w.archiveFinished(before))

        assertEquals(listOf("newer"), words(s.archivedPageFile(task)))
        assertEquals("the older ones are beside them", listOf("older"), words(s.archivedPageFile("$task-2")))
    }

    // ---- putting back ----

    @Test fun `putting a task back does not replace a page that is live`() = runBlocking {
        val list = list()
        val task = finished(list, "done", "archived")
        w.archiveFinished(before)
        byHand(task, NodeType.TASK, list, "- [x] newer ^n")

        assertEquals(1, w.restoreArchived(list, setOf(task)))

        assertEquals(listOf("done"), live(list))
        assertEquals(listOf("newer"), live(task))
        assertEquals("and the archived one is kept", listOf("archived"), words(s.archivedPageFile("$task-2")))

        assertEquals("nor is the task kept on its list for good", 1, w.archiveFinished(before))
        assertEquals(listOf("newer"), words(s.archivedPageFile(task)))
        assertEquals(listOf("archived"), words(s.archivedPageFile("$task-2")))
    }

    @Test fun `a full disk at any step of putting back loses nothing, and asking again finishes it`() = runBlocking {
        listOf("the task's page", "the page", "the archive").forEach { step ->
            val list = list()
            val task = finished(list, "done", "its note")
            typedOn(list)
            finished(list, "other")
            assertEquals(5, w.archiveFinished(before))
            val these = setOf(task) + s.readArchivedLines(list).filter { "by hand" in it }
            val stuck = broken(when (step) {
                "the archive" -> s.archiveFile(list)
                "the page" -> s.pageFile(list)
                else -> s.pageFile(task)
            })

            fails { w.restoreArchived(list, these) }

            assertEquals("$step: still in the archive", listOf("done") + typed + "other", archived(list))
            assertEquals("$step: the index says what the files do", "done" in live(list), index.children(list).any { it.title == "done" })
            assertTrue("$step: a line on its list has its page", "done" !in live(list) || s.pageFile(task).exists())
            assertEquals("$step: the note is somewhere", listOf("its note"), live(task).ifEmpty { words(s.archivedPageFile(task)) })

            stuck.delete()
            assertEquals(step, 4, w.restoreArchived(list, these))

            assertEquals("$step: once, not twice", listOf("done") + typed, live(list))
            assertEquals(step, listOf("its note"), live(task))
            assertFalse(step, s.archivedPageFile(task).exists())
            assertEquals(step, listOf("other"), archived(list))
            w.removeBlock(list)     // put back, it is still long finished, and the next sweep takes it
        }
    }

    @Test fun `a task archived twice with different words comes back as both, and only one has the id`() = runBlocking {
        val list = list()
        val task = finished(list, "done", "its note")
        // The sweep stops with the line in the archive and on the page, and then it is retitled.
        val stuck = broken(s.pageFile(list))
        fails { w.archiveFinished(before) }
        stuck.delete()
        w.editTask(task) { it.copy(title = "done properly") }
        assertEquals(1, w.archiveFinished(before))
        assertEquals(listOf("done", "done properly"), archived(list))

        assertEquals(2, w.restoreArchived(list, setOf(task)))

        assertEquals(listOf("done", "done properly"), live(list))
        assertEquals("the later one is the task", listOf("", task), s.readPage(list)!!.blocks.map { (it as TaskRef).id })
        assertEquals(listOf("its note"), live(task))
        assertEquals("and both can be archived again", 2, w.archiveFinished(before))
        assertEquals(emptyList<String>(), live(list))
        assertFalse(s.pageFile(task).exists())
    }

    @Test fun `one of those is put back alone when it is the one asked for`() = runBlocking {
        val list = list()
        s.writeArchivedLines(list, listOf("- [x] old words ^t done:2026-01-01", "- [x] new words ^t done:2026-01-01"))

        assertEquals(1, w.restoreArchived(list, setOf("- [x] new words ^t done:2026-01-01")))
        assertEquals(listOf("new words") to listOf("old words"), live(list) to archived(list))
        assertEquals(1, w.restoreArchived(list, setOf("- [x] old words ^t done:2026-01-01")))

        assertEquals(listOf("new words", "old words"), live(list))
        assertEquals(listOf("t", ""), s.readPage(list)!!.blocks.map { (it as TaskRef).id })
        assertEquals(emptyList<String>(), archived(list))
    }

    @Test fun `putting one hand-written line back leaves the others archived`() = runBlocking {
        byHand("list", NodeType.LIST, null, "- [x] one done:2026-01-01", "- [x] two done:2026-01-01", "- [x] three done:2026-01-01")
        assertEquals(3, w.archiveFinished(before))

        assertEquals(1, w.restoreArchived("list", setOf(s.readArchivedLines("list")[1])))

        assertEquals(listOf("two"), live("list"))
        assertEquals(listOf("one", "three"), archived("list"))
    }

    @Test fun `a task that is on its list again keeps what it says, and the archived line comes beside it`() = runBlocking {
        val list = list()
        val task = finished(list, "done")
        w.archiveFinished(before)
        byHand(list, NodeType.LIST, null, "- [ ] done, but not quite ^$task")

        assertEquals(1, w.restoreArchived(list, setOf(task)))

        assertEquals(listOf("done, but not quite", "done"), live(list))
        assertEquals(listOf(task, ""), s.readPage(list)!!.blocks.map { (it as TaskRef).id })
        assertEquals(emptyList<String>(), archived(list))

        // The same when it is on some other list by now.
        val other = list()
        s.writeArchivedLines(other, listOf("- [x] done ^$task done:2026-01-01"))
        assertEquals(1, w.restoreArchived(other, setOf(task)))
        assertEquals(listOf(""), s.readPage(other)!!.blocks.map { (it as TaskRef).id })
    }

    @Test fun `a line an older build archived twice comes back once`() = runBlocking {
        val list = list()
        val task = finished(list, "done")
        w.archiveFinished(before)
        s.writeArchivedLines(list, s.readArchivedLines(list) + s.readArchivedLines(list))

        w.restoreArchived(list, setOf(task))

        assertEquals(listOf("done"), live(list))
        assertEquals(emptyList<String>(), archived(list))
    }

    @Test fun `hand-written lines come back from the archive`() = runBlocking {
        byHand("list", NodeType.LIST, null, "- [x] one done:2026-01-01", "- [ ] two", "- [x] three done:2026-01-01")
        assertEquals(2, w.archiveFinished(before))
        assertEquals(2, w.restoreAllArchived())
        assertEquals(listOf("two", "one", "three"), live("list"))
        assertEquals(emptyList<String>(), archived("list"))
    }

    // ---- an event's notes ----

    @Test fun `deleting a page takes the notes of the events on it`() = runBlocking {
        val list = list()
        val task = w.addBlock(list, NodeType.TASK, "task")
        byHand(task, NodeType.TASK, list, "@ 2026-12-22T10:00/2026-12-22T11:00 Standup ^meeting")
        assertTrue("the line is an event", s.readPage(task)!!.blocks.single() is EventRef)
        byHand("meeting", NodeType.EVENT, task, "what was said")

        w.removeBlock(task)

        assertFalse(s.pageFile(task).exists())
        assertFalse("nothing names it any more", s.pageFile("meeting").exists())
    }

    @Test fun `a task moved to another workspace leaves no notes of its events behind`() = runBlocking {
        val b = WorkspaceStore(File(tmp.root, "b"), "b").also { it.scaffold("B", 1_787_000_000_000L) }
        val wb = WorkspaceWriter(b, index, "test", null)
        val to = wb.createTopLevel(NodeType.LIST, "To")
        val list = list()
        val task = w.addBlock(list, NodeType.TASK, "task")
        byHand(task, NodeType.TASK, list, "@ 2026-12-22T10:00/2026-12-22T11:00 Standup ^meeting")
        byHand("meeting", NodeType.EVENT, task, "what was said")

        assertEquals(1, w.moveLinesTo(wb, listOf(task), to))

        assertEquals(listOf("what was said"), words(b.pageFile("meeting")))
        assertFalse("the original still syncs from where it was", s.pageFile("meeting").exists())
    }
}
