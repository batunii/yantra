package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.ImageRef
import ie.shoonya.yantra.data.format.InkRef
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.workspace.SmartListDef
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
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
 * An id read out of a shared file is a file name, never a path.
 *
 * Every id on a page — a task's, an event's, a drawing's, a picture's — and a page's own `id:` are
 * written by whoever else shares the repository, and each becomes `pages/<id>.<ext>`. An id of
 * `../../<other workspace>/pages/<id>` reached out of the workspace: deleting the line or the page
 * holding it deleted or blanked a file in another workspace on the same phone. The rule is the
 * pinned in `conformance/ids/file-names.json` so the two apps can answer alike.
 *
 * Each test first shows that its id, joined to the directory the way it used to be, does name the
 * victim ([assertReaches]) — otherwise an untouched victim proves only that the path was wrong.
 */
class AnIdIsNeverAPathTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var a: WorkspaceStore
    private lateinit var b: WorkspaceStore

    /** From `a/pages/`, the victim page in the workspace beside it. */
    private val escape = "../../b/pages/victim"

    private val victimBytes = "---\nid: victim\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n- [ ] mine ^m1\n".toByteArray()
    private val victimInk = WorkspaceStore.encodeInk(listOf(byteArrayOf(1, 2, 3)))
    private val victimJpg = byteArrayOf(9, 9, 9)

    private fun victim(ext: String) = File(tmp.root, "b/pages/victim.$ext")

    @Before fun setUp() {
        a = WorkspaceStore(File(tmp.root, "a"), "a").also { it.scaffold("A", 1_787_000_000_000L) }
        b = WorkspaceStore(File(tmp.root, "b"), "b").also { it.scaffold("B", 1_787_000_000_000L) }
        victim("md").writeBytes(victimBytes)
        victim("ink").writeBytes(victimInk)
        victim("jpg").writeBytes(victimJpg)
        victim("json").writeBytes(byteArrayOf(7))
    }

    private fun assertVictimUntouched() {
        assertArrayEquals("the other workspace's page", victimBytes, victim("md").readBytes())
        assertArrayEquals("the other workspace's drawing", victimInk, victim("ink").readBytes())
        assertArrayEquals("the other workspace's picture", victimJpg, victim("jpg").readBytes())
        assertArrayEquals("the file beside them", byteArrayOf(7), victim("json").readBytes())
    }

    /** `<dir>/<id>.<ext>`, unchecked, is the victim: what the store made of an id before the rule. */
    private fun assertReaches(dir: String, id: String, ext: String) {
        val joined = File(File(tmp.root, dir), "$id.$ext")
        assertTrue("$joined is there", joined.exists())
        assertEquals(victim(ext).canonicalPath, joined.canonicalPath)
    }

    /** The ids on [page] as anybody reading the file gets them: a path survives being written down. */
    private fun idsOn(page: String): List<String> =
        PageCodec.decode(File(tmp.root, "a/pages/$page.md").readText()).blocks.map {
            when (it) {
                is InkRef -> it.id
                is ImageRef -> it.uri
                is TaskRef -> it.id
                else -> error("not one of ours: $it")
            }
        }

    private fun page(id: String, vararg blocks: ie.shoonya.yantra.data.format.Block) = PageDoc(
        id = id, type = NodeType.LIST, parent = null, title = id,
        modifiedAt = Instant.ofEpochMilli(1_787_000_000_000L), device = null, blocks = blocks.toList(),
    )

    private val fixture = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .map { File(it, "conformance/ids/file-names.json") }
        .first { it.exists() }
        .let { Json.parseToJsonElement(it.readText()).jsonObject }

    private val cases: List<Pair<String, Boolean>> = fixture.getValue("cases").jsonArray.map {
        val o = it.jsonObject
        o.getValue("id").jsonPrimitive.content to o.getValue("fileName").jsonPrimitive.boolean
    }

    @Test fun `which ids name a file is what the fixture says`() {
        for ((id, ok) in cases) assertEquals("'$id'", ok, WorkspaceStore.isFileName(id))
    }

    @Test fun `an id that is not a file name resolves nowhere inside either workspace`() {
        val root = tmp.root.canonicalPath
        for ((id, ok) in cases) {
            val files = listOf(a.pageFile(id), a.inkFile(id), a.imageFile(id), a.archiveFile(id), a.archivedPageFile(id), a.smartListFile(id))
            for (f in files) {
                if (ok) assertTrue("'$id' -> $f", f.canonicalPath.startsWith(File(root, "a").path + File.separator))
                else assertFalse("'$id' -> $f", f.canonicalPath.startsWith(root))
            }
        }
    }

    @Test fun `deleting a page leaves another workspace's files alone`() {
        a.writePage(page("list", InkRef(escape), ImageRef(escape), TaskRef(escape, "theirs")))

        assertEquals(listOf(escape, escape, escape), idsOn("list"))
        for (ext in listOf("md", "ink", "jpg")) assertReaches("a/pages", escape, ext)

        a.deletePage("list")

        assertVictimUntouched()
        assertFalse(a.pageFile("list").exists())
    }

    @Test fun `deleting the lines through the writer leaves another workspace's files alone`() = runBlocking {
        val index = FileIndex()
        val w = WorkspaceWriter(a, index, "test", null)
        a.writePage(page("list", InkRef(escape), ImageRef(escape), TaskRef(escape, "theirs"), TaskRef("t1", "kept")))
        index.rebuild(a)
        assertEquals(listOf(escape, escape, escape, "t1"), idsOn("list"))
        for (ext in listOf("md", "ink", "jpg")) assertReaches("a/pages", escape, ext)

        // By its id for the drawing and the task, by its place for the picture, which has none.
        assertEquals(2, w.removeLines(listOf(escape, "list~1")))
        assertVictimUntouched()
        w.removeBlock(escape)

        assertVictimUntouched()
        assertEquals(listOf("t1"), idsOn("list"))
    }

    @Test fun `a drawing cleared or drawn under a path id does not reach outside`() = runBlocking {
        val w = WorkspaceWriter(a, FileIndex(), "test", null)
        assertReaches("a/pages", escape, "ink")

        w.writeInk(escape, emptyList())
        assertVictimUntouched()

        w.writeInk(escape, listOf(byteArrayOf(4, 5, 6)))
        assertVictimUntouched()
        assertEquals(emptyList<ByteArray>(), a.readInk(escape))
    }

    @Test fun `a page whose own id is a path is written back where it was read`() = runBlocking {
        val index = FileIndex()
        val w = WorkspaceWriter(a, index, "test", null)
        File(tmp.root, "a/pages/x.md").writeText(
            "---\nid: $escape\ntype: list\nmodified_at: 2026-01-01T00:00:00Z\n---\n- [ ] hello ^h1\n"
        )

        assertEquals(escape, PageCodec.decode(File(tmp.root, "a/pages/x.md").readText()).id)
        assertReaches("a/pages", escape, "md")
        assertEquals("x", a.readPage("x")?.id)
        assertEquals(listOf("x"), a.readPages().map { it.id }.filter { it == "x" || it == escape })

        index.rebuild(a)
        w.editPage("x") { it.copy(title = "renamed") }

        assertVictimUntouched()
        assertTrue(File(tmp.root, "a/pages/x.md").readText().contains("title: renamed"))
    }

    @Test fun `a move copies nothing from outside the workspace it leaves`() {
        val c = WorkspaceStore(File(tmp.root, "c"), "c").also { it.scaffold("C", 1_787_000_000_000L) }

        for (ext in listOf("md", "ink", "jpg")) assertReaches("a/pages", escape, ext)
        assertEquals(emptyList<File>(), a.subtreeFiles(escape))
        c.adopt(a, escape)

        assertEquals(emptyList<String>(), File(tmp.root, "c/pages").list()!!.filter { it.startsWith("victim") })
        assertVictimUntouched()
    }

    @Test fun `a smart list or an archive named by a path does not reach outside`() {
        // The same victim, from each directory an id is joined to. They have to exist: a path
        // through a directory that is not there reaches nothing, whatever the rule.
        File(tmp.root, "a/archive/pages").mkdirs()
        val fromSmart = "../../../../b/pages/victim"
        val fromArchive = escape
        val fromArchivedPages = "../../../b/pages/victim"
        assertReaches("a/.yantra/meta/smartlists", fromSmart, "json")
        assertReaches("a/archive", fromArchive, "md")
        assertReaches("a/archive/pages", fromArchivedPages, "md")

        a.writeSmartList(SmartListDef(nodeId = fromSmart, filterJson = "{}"))
        assertVictimUntouched()
        a.deleteSmartList(fromSmart)
        assertVictimUntouched()
        assertEquals(emptyList<String>(), a.readArchivedLines(fromArchive))
        a.writeArchivedLines(fromArchive, listOf("- [x] not here ^z"))
        assertVictimUntouched()
        a.writeArchivedLines(fromArchive, emptyList())
        assertVictimUntouched()
        a.moveToArchive(escape)                     // out of pages/, which would delete it there
        assertVictimUntouched()
        a.restoreFromArchive(fromArchivedPages)     // and the same out of archive/pages/
        assertVictimUntouched()
    }

    @Test fun `an id too long or too strange to be a file is refused, not thrown at the keyboard`() = runBlocking {
        val index = FileIndex()
        val w = WorkspaceWriter(a, index, "test", null)
        for (id in listOf("x".repeat(300), "a\u0000b")) {
            a.writePage(page("list", TaskRef(id, "theirs")))
            assertEquals(listOf(id), idsOn("list"))
            index.rebuild(a)

            assertEquals("", w.addBlock(id, NodeType.TASK, "a subtask"))
        }
    }

    @Test fun `an empty id names no file either`() = runBlocking {
        val w = WorkspaceWriter(a, FileIndex(), "test", null)
        w.writeInk("", listOf(byteArrayOf(1)))
        a.writeImage("", byteArrayOf(1))
        assertEquals(emptyList<String>(), File(tmp.root, "a/pages").list()!!.filter { it.startsWith(".") })
    }
}
