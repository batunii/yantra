package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.ImageEmbed
import ie.shoonya.yantra.data.format.ImageRef
import ie.shoonya.yantra.data.format.Prose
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
}
