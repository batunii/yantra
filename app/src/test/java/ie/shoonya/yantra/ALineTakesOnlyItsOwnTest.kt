package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.ImageEmbed
import ie.shoonya.yantra.data.format.ImageRef
import ie.shoonya.yantra.data.format.InkRef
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
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

/** What goes with a line that is deleted, moved or archived: what is its own, and nothing another has a use for. */
class ALineTakesOnlyItsOwnTest {

    @get:Rule val tmp = TemporaryFolder()

    private val index = FileIndex()
    private lateinit var a: WorkspaceStore
    private lateinit var b: WorkspaceStore
    private lateinit var wa: WorkspaceWriter
    private lateinit var wb: WorkspaceWriter
    private lateinit var list: String
    private lateinit var other: String
    private lateinit var inB: String

    @Before fun setUp() = runBlocking {
        a = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        b = WorkspaceStore(File(tmp.root, "b"), "b").also { it.scaffold("B", 1_787_000_000_000L) }
        wa = WorkspaceWriter(a, index, "test", null)
        wb = WorkspaceWriter(b, index, "test", null)
        list = wa.createTopLevel(NodeType.LIST, "List")
        other = wa.createTopLevel(NodeType.LIST, "Other")
        inB = wb.createTopLevel(NodeType.LIST, "In B")
    }

    private suspend fun put(page: String, vararg lines: Block) = wa.editPage(page) { it.copy(blocks = lines.toList()) }

    /** Every way [line], the second of three on [list], can leave it. */
    private val waysOut: Map<String, suspend (Block) -> Unit> = mapOf(
        "deleted" to { _ -> wa.removeBlock("$list~1") },
        "deleted in a selection" to { _ -> wa.removeLines(listOf("$list~1")) },
        "deleted with the text around it" to { _ -> wa.editTextRange("$list~0", 0, "$list~2", 3, WorkspaceWriter.RangeEdit.DELETE) },
        "moved to another workspace" to { _ -> wa.moveLinesTo(wb, listOf("$list~1"), inB) },
        "deleted with the task it is under" to { line ->
            val task = wa.addBlock(list, NodeType.TASK, "task")
            wa.addBlock(task, NodeType.PARAGRAPH, "x")
            put(task, line)
            wa.removeLines(listOf("$list~1"))
            wa.removeBlock(task)
        },
    )

    // ---- pictures ----

    @Test fun `a picture goes with the last line that shows it, and not before`() = runBlocking {
        val lost = ArrayList<String>()
        for ((way, leave) in waysOut) for (second in listOf(ImageRef("pic"), Bullet(ImageEmbed.of("pic")))) {
            a.writeImage("pic", byteArrayOf(1, 2))
            put(list, Prose("one"), ImageRef("pic"), Prose("two"))
            put(other, second)
            leave(ImageRef("pic"))
            if (!a.hasImage("pic")) lost += way

            put(other)
            put(list, Prose("one"), ImageRef("pic"), Prose("two"))
            leave(ImageRef("pic"))
            assertFalse("$way: nothing shows it any more", a.hasImage("pic"))
            b.imageFile("pic").delete()
        }
        assertEquals("the other line still shows it", emptyList<String>(), lost.distinct())
    }

    @Test fun `a picture on an archived page, or maybe on one that cannot be read, stays`() = runBlocking {
        a.writeImage("pic", byteArrayOf(1, 2))
        a.writePage(a.readPage(other)!!.copy(id = "done", type = NodeType.TASK, parent = other, blocks = listOf(ImageRef("pic"))))
        a.moveToArchive("done")
        put(list, Prose("one"), ImageRef("pic"), Prose("two"))
        wa.removeLines(listOf("$list~1"))
        assertTrue("it is there when the task is put back", a.hasImage("pic"))

        a.archivedPageFile("done").delete()
        a.pageFile(other).setReadable(false)
        try {
            assumeFalse("running as root", a.pageFile(other).canRead())
            a.deletePicture("pic")
            assertTrue("nobody can say it is not on that one", a.hasImage("pic"))
        } finally {
            a.pageFile(other).setReadable(true)
        }
        put(list)
        a.deletePicture("pic")
        assertFalse(a.hasImage("pic"))
    }

    // ---- a line with the id of a list ----

    @Test fun `a line with the id of a list does not take the list with it`() = runBlocking {
        val kept = wa.createTopLevel(NodeType.LIST, "Kept")
        put(kept, TaskRef("on-it", "on it", TaskStatus.DONE))      // nothing open, which would keep it from the archive
        val before = a.pageFile(kept).readText()
        val long = LocalDate.parse("2026-01-01")
        val lines = listOf(TaskRef(kept, "theirs", TaskStatus.DONE, doneAt = long), InkRef(kept))
        val ways: Map<String, suspend (Block) -> Unit> = mapOf(
            "deleted with the text around it" to waysOut.getValue("deleted with the text around it"),
            "deleted with the task it is under" to waysOut.getValue("deleted with the task it is under"),
            "moved with what it is under" to { line ->
                val head = wa.addBlock(list, NodeType.TASK, "head")
                wa.editPage(list) { it.copy(blocks = it.blocks + if (line is TaskRef) line.copy(indent = 1) else InkRef(kept, 1)) }
                wa.moveLinesTo(wb, listOf(head), inB)
            },
            "moved with the task it is under" to { line ->
                val task = wa.addBlock(list, NodeType.TASK, "task")
                wa.addBlock(task, NodeType.PARAGRAPH, "x")
                put(task, line)
                wa.moveLineTo(wb, task, inB)
            },
            "moved to another list" to { line ->
                val head = wa.addBlock(list, NodeType.TASK, "head")
                wa.editPage(list) { it.copy(blocks = it.blocks + if (line is TaskRef) line.copy(indent = 1) else InkRef(kept, 1)) }
                wa.moveLines(listOf(head), other)
            },
            "archived" to { _ -> wa.archiveFinished(LocalDate.parse("2026-06-01")) },
        )
        val taken = ArrayList<String>()
        for ((way, leave) in ways) for (line in lines) {
            put(list, Prose("one"), line, Prose("two"))
            leave(line)
            val now = a.pageFile(kept).takeIf { it.exists() }?.readText()
            if (now != before || b.pageFile(kept).exists()) taken += "$way, by ${line::class.simpleName}"
            a.pageFile(kept).writeText(before)
            put(other)
            wb.editPage(inB) { it.copy(blocks = emptyList()) }
            b.readPages().forEach { if (it.id != inB) b.pageFile(it.id).delete() }
        }
        assertEquals(emptyList<String>(), taken)
    }

    @Test fun `nor when the index takes its id for the line's`() = runBlocking {
        val kept = wa.createTopLevel(NodeType.LIST, "Kept")
        val before = a.pageFile(kept).readText()
        // One row for an id: here the line's, which is what somebody sees and deletes.
        val w = WorkspaceWriter(a, object : IndexPort by index {
            override suspend fun node(id: String) = index.node(id)?.let { if (id == kept) it.copy(parentId = list) else it }
        }, "test", null)
        for (leave in listOf<suspend () -> Unit>({ w.removeBlock(kept) }, { w.removeLines(listOf(kept)) }, { w.convertBlock(kept, NodeType.BULLET) }, { w.reparent(kept, other) })) {
            put(list, TaskRef(kept, "theirs"))
            leave()
            assertEquals(before, a.pageFile(kept).takeIf { it.exists() }?.readText())
            assertTrue("the line has gone", a.readPage(list)!!.blocks.none { it is TaskRef })
        }
    }

    @Test fun `a list itself can still go into a group, and a task takes its page to another list`() = runBlocking {
        val group = wa.createTopLevel(NodeType.GROUP, "Group")
        wa.reparent(other, group)
        assertEquals(group, a.readPage(other)!!.parent)

        val task = wa.addBlock(list, NodeType.TASK, "task")
        wa.addBlock(task, NodeType.PARAGRAPH, "x")
        wa.reparent(task, other)
        assertEquals(other, a.readPage(task)!!.parent)
    }

    @Test fun `deleting the list itself still does`() = runBlocking {
        val task = wa.addBlock(list, NodeType.TASK, "task")
        wa.addBlock(task, NodeType.TASK, "child")
        wa.removeBlock(list)
        assertFalse(a.pageFile(list).exists())
        assertFalse(a.pageFile(task).exists())

        val group = wa.createTopLevel(NodeType.GROUP, "Group")
        wa.editPage(other) { it.copy(parent = group) }
        wa.removeBlock(other)
        assertFalse("one in a group", a.pageFile(other).exists())
    }
}
