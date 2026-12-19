package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.ImageRef
import ie.shoonya.yantra.data.format.InkRef
import ie.shoonya.yantra.data.format.Numbered
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.format.EventRef
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A line that was moved is where it was put — in the file, in the index, and after the index has
 * been thrown away and read again.
 *
 * The report was "I change their positions, and when I come back they have switched back". Each
 * test here is one way a position could fail to stick, run through the real writer against real
 * files, with the index standing in for Room (see [FileIndex]).
 */
class ThingsStayInPlaceTest {

    @get:Rule val tmp = TemporaryFolder()

    private val index = FileIndex()

    private fun store(): WorkspaceStore =
        WorkspaceStore(tmp.newFolder("ws")).also { it.scaffold("test", 1_787_000_000_000L) }

    private fun text(b: Block): String = when (b) {
        is TaskRef -> b.title
        is Prose -> b.text
        is Heading -> b.text
        is Bullet -> b.text
        is Numbered -> b.text
        is ImageRef -> "image:${b.uri}"
        is InkRef -> "ink"
        is EventRef -> b.title
    }

    private fun onDisk(store: WorkspaceStore, page: String) =
        PageCodec.decode(store.pageFile(page).readText()).blocks.map(::text)

    /** What a cold start would show: nothing remembered, the files read from scratch, rank order. */
    private fun afterReimport(store: WorkspaceStore, page: String) =
        WorkspaceReconciler.read(WorkspaceStore(store.root, store.id), now = 0L).nodes
            .filter { it.parentId == page }.sortedBy { it.rank }.map { it.title.orEmpty() }

    @Test fun `a moved task is where it was put, on disk and after a re-import`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val a = w.addBlock(list, NodeType.TASK, "a")
        w.addBlock(list, NodeType.TASK, "b")
        val c = w.addBlock(list, NodeType.TASK, "c")
        // A task that has been written in owns a page of its own; its place is still its line's.
        w.addBlock(c, NodeType.PARAGRAPH, "a note inside c")

        w.moveBlock(c, 0)
        w.normalizeIndents(list)
        assertEquals(listOf("c", "a", "b"), onDisk(store, list))
        assertEquals(listOf("c", "a", "b"), index.children(list).map { it.title })
        assertEquals(listOf("c", "a", "b"), afterReimport(store, list))

        w.moveBlock(a, 2)
        assertEquals(listOf("c", "b", "a"), afterReimport(store, list))
    }

    /**
     * Moving is structural, and the index has to know before the call returns.
     *
     * It was filed as a plain edit, whose rebuild waits for typing to stop. For those 200ms the
     * index still described the page as it had been — and every block the format does not name is
     * known by its line number, so each such id named a *different line* than it had a moment
     * before. Anything that acted on what the screen was holding in that window — the page being
     * left, which prunes trailing blanks by id — acted on the wrong line.
     */
    @Test fun `the index knows about a move the moment it has happened`() = runBlocking {
        val store = store()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val w = WorkspaceWriter(store, index, "test", scope)
            val list = w.createTopLevel(NodeType.LIST, "L")
            val page = w.addBlock(list, NodeType.TASK, "page")
            w.addBlock(page, NodeType.PARAGRAPH, "one")
            w.addBlock(page, NodeType.PARAGRAPH, "two")
            val sub = w.addBlock(page, NodeType.TASK, "sub")

            w.moveBlock(sub, 0)

            assertEquals(listOf("sub", "one", "two"), onDisk(store, page))
            assertEquals(
                "the index is still describing the page as it was before the move",
                listOf("sub", "one", "two"), index.children(page).map { it.title },
            )
        } finally {
            scope.cancel()
        }
    }

    /**
     * A new line goes after the line the caret was in, even when that line reads the same as one
     * above it.
     *
     * Blocks without an id were found by `indexOf`, which is equality — and two blank paragraphs,
     * or two bullets saying the same thing, are equal. The lower one was therefore looked up as the
     * upper one, matched nothing, and the new line fell through to "append": Enter on the second
     * blank line of a page put the caret's new line at the very bottom.
     */
    @Test fun `a line added after one of two identical lines lands after that one`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val page = w.addBlock(list, NodeType.TASK, "page")
        w.addBlock(page, NodeType.BULLET, "same")
        val second = w.addBlock(page, NodeType.BULLET, "same")
        w.addBlock(page, NodeType.PARAGRAPH, "last")

        w.addBlock(page, NodeType.PARAGRAPH, "new", afterId = second)

        assertEquals(listOf("same", "same", "new", "last"), onDisk(store, page))
    }

    /** The same lookup, where it decides what gets moved rather than where something lands. */
    @Test fun `the second of two identical pictures can be moved`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val page = w.addBlock(list, NodeType.TASK, "page")
        w.addBlock(page, NodeType.IMAGE, "pic")
        w.addBlock(page, NodeType.PARAGRAPH, "words")
        val second = w.addBlock(page, NodeType.IMAGE, "pic")

        w.moveBlock(second, 1)

        assertEquals(listOf("image:pic", "image:pic", "words"), onDisk(store, page))
    }

    /**
     * A long page, or a drawing with a lot of strokes in it, is still a page the index can read.
     *
     * This is the one that was seen on a phone: "rank generation did not converge between 'zzz…'
     * and 'null'". The importer numbered what it read by chaining ranks, the chain grew a character
     * every six items, and somewhere past the 760th it threw. A throw there is not a bad row, it is
     * no index at all for that workspace — every write after it reached the file and none reached
     * the screen, so anything moved was back where it had been the next time it was looked at.
     *
     * Writing a lot by hand in one task is how a drawing gets that many strokes.
     */
    @Test fun `a thousand strokes in one task do not stop the workspace being read`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val a = w.addBlock(list, NodeType.TASK, "a")
        val b = w.addBlock(list, NodeType.TASK, "b")
        val ink = w.addBlock(a, NodeType.INK, "")
        val strokes = List(2_000) { byteArrayOf((it shr 8).toByte(), it.toByte()) }
        store.writeInk(ink, strokes)

        w.moveBlock(b, 0)

        assertEquals(listOf("b", "a"), index.children(list).map { it.title })
        val read = WorkspaceReconciler.read(WorkspaceStore(store.root, store.id), now = 0L)
        val mine = read.ink.filter { it.nodeId == ink }
        assertEquals("strokes were lost or repeated", 2_000, mine.size)
        assertEquals("two strokes share an id", 2_000, mine.map { it.id }.toSet().size)
        assertEquals("strokes are out of file order", strokes.map { it.toList() }, mine.sortedBy { it.rank }.map { it.data.toList() })
        assertEquals("a rank grows with the number of strokes before it", mine.first().rank.length, mine.last().rank.length)
    }

    /** The same for the lines of a page, which were numbered by the same chain. */
    @Test fun `a page of a thousand lines keeps every line, in order, with a short rank`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val page = w.addBlock(list, NodeType.TASK, "page")
        w.addBlock(page, NodeType.BULLET, "first")   // a task has no page until it has a line
        val doc = PageCodec.decode(store.pageFile(page).readText())
        store.writePage(doc.copy(blocks = List(2_000) { Bullet("line $it", 0) }))

        val rows = afterReimport(store, page)
        assertEquals(List(2_000) { "line $it" }, rows)
        val again = WorkspaceReconciler.read(WorkspaceStore(store.root, store.id), now = 0L).nodes.filter { it.parentId == page }
        assertEquals("two lines share an id", 2_000, again.map { it.id }.toSet().size)
        assertEquals(6, again.maxOf { it.rank.length })
    }

    /**
     * Reading the same files twice names everything the same way, and adding to the end renames
     * nothing that was already there — a stroke's id is made from its rank, and the index decides
     * what to rewrite by comparing ids.
     */
    @Test fun `a stroke keeps its id when more are drawn after it`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val a = w.addBlock(list, NodeType.TASK, "a")
        val ink = w.addBlock(a, NodeType.INK, "")
        fun ids() = WorkspaceReconciler.read(WorkspaceStore(store.root, store.id), now = 0L)
            .ink.filter { it.nodeId == ink }.sortedBy { it.rank }.map { it.id }

        store.writeInk(ink, List(40) { byteArrayOf(it.toByte()) })
        val before = ids()
        assertEquals(before, ids())
        store.writeInk(ink, List(1_500) { byteArrayOf(it.toByte()) })
        assertEquals(before, ids().take(40))
    }
}
