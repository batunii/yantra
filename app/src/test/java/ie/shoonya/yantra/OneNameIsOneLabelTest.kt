package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.data.label.LabelRegistry
import ie.shoonya.yantra.data.workspace.LabelDef
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import ie.shoonya.yantra.data.workspace.WorkspaceWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Within a workspace, a name is one label.
 *
 * The registry this was written against is a real one: thirteen entries, twelve under the id of
 * one workspace and one under the id of another, and one name in it twice. Both halves are here —
 * a label that exists is not made again, and a file that already says a name twice is brought back
 * to saying it once, with nothing a task was carrying lost on the way.
 */
class OneNameIsOneLabelTest {

    @get:Rule val tmp = TemporaryFolder()

    private val ws = "41e6bcd3-0000-4000-8000-000000000000"
    private val index = FileIndex()
    private val picked = LabelPalette.swatches.map { it.light }.first { it != LabelPalette.defaultFor("questions") }
    private val seeded = LabelPalette.defaultFor("questions")

    private fun store(id: String = ws): WorkspaceStore =
        WorkspaceStore(tmp.newFolder(), id).also { it.scaffold("test", 1_787_000_000_000L) }

    // ---- making one ----

    @Test fun `making a label that exists gives back the one that exists`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val first = w.labelNamed("Questions", picked)

        // However it is typed, and whatever colour came with the asking.
        assertEquals(first, w.labelNamed("questions", seeded))
        assertEquals(first, w.labelNamed("QUESTIONS ", null))
        assertEquals(first, w.labelNamed(" questions", 0xFF00FF00))

        assertEquals(listOf(LabelDef("$ws:label:questions", "Questions", picked)), store.readLabels())
    }

    @Test fun `a different name is a different label`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        w.labelNamed("questions", null)
        w.labelNamed("question", null)
        w.labelNamed("questions-2", null)
        assertEquals(listOf("questions", "question", "questions-2"), store.readLabels().map { it.name })
    }

    /** The id is this workspace's for the name, whatever a caller happened to be holding. */
    @Test fun `a recolour finds its label by name and leaves it where it was`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        w.labelNamed("Questions", seeded)
        w.labelNamed("later", null)

        w.upsertLabel(LabelDef(id = ":label:questions", name = "questions", color = picked))

        assertEquals(
            listOf(LabelDef("$ws:label:questions", "Questions", picked), LabelDef("$ws:label:later", "later", null)),
            store.readLabels(),
        )
    }

    // ---- a file that already says a name twice ----

    /** The shape found in the wild: the same name under a blank prefix and under the workspace's. */
    private val twice = listOf(
        LabelDef(":label:errands", "errands", 0xFF112233),
        LabelDef(":label:questions", "questions", picked),
        LabelDef("$ws:label:questions", "Questions", seeded),
        LabelDef(":label:reading", "reading", null),
    )

    @Test fun `one entry per name, the first one's place and spelling, under this workspace's id`() {
        val merged = LabelRegistry.merged(ws, twice)
        assertEquals(
            listOf(
                LabelDef("$ws:label:errands", "errands", 0xFF112233),
                LabelDef("$ws:label:questions", "questions", picked),
                LabelDef("$ws:label:reading", "reading", null),
            ),
            merged,
        )
    }

    @Test fun `a colour somebody picked outlives a seeded one, whichever came first`() {
        val a = LabelDef(":label:questions", "questions", seeded)
        val b = LabelDef("$ws:label:questions", "questions", picked)
        val none = LabelDef("x:label:questions", "questions", null)
        assertEquals(picked, LabelRegistry.merged(ws, listOf(a, b)).single().color)
        assertEquals(picked, LabelRegistry.merged(ws, listOf(b, a)).single().color)
        assertEquals(picked, LabelRegistry.merged(ws, listOf(b, none)).single().color)
        assertEquals(seeded, LabelRegistry.merged(ws, listOf(a, none)).single().color)
    }

    @Test fun `of two picked colours the later entry's is kept`() {
        val other = LabelPalette.swatches.map { it.light }.last { it != seeded && it != picked }
        val merged = LabelRegistry.merged(ws, listOf(
            LabelDef(":label:questions", "questions", picked),
            LabelDef("$ws:label:questions", "questions", other),
        ))
        assertEquals(other, merged.single().color)
    }

    @Test fun `a registry with nothing to merge is handed back as it is`() {
        val clean = LabelRegistry.merged(ws, twice)
        assertSame(clean, LabelRegistry.merged(ws, clean))
    }

    /**
     * The blank prefix is not an error in the one workspace whose id is blank — the personal one.
     * There it is the right id, and the entry carrying another workspace's is the stray.
     */
    @Test fun `in the workspace with no id the blank form is the one that stands`() {
        assertEquals(
            listOf(":label:errands", ":label:questions", ":label:reading"),
            LabelRegistry.merged("", twice).map { it.id },
        )
    }

    @Test fun `opening the workspace rewrites the file once and never again`() {
        val store = store()
        store.writeLabels(twice)

        assertTrue(store.mergeDuplicateLabels())
        val file = store.root.walkTopDown().first { it.name == "labels.json" }
        val bytes = file.readBytes().toList()
        assertEquals(3, store.readLabels().size)

        assertFalse("a clean registry was written again", store.mergeDuplicateLabels())
        assertEquals(bytes, file.readBytes().toList())
        assertFalse(WorkspaceStore(store.root, ws).mergeDuplicateLabels())
    }

    /**
     * Nothing a task carried is gone afterwards. A task names its tags by word, on its own line,
     * so the merge has no reference to re-point — which is the claim, and this is the check of it:
     * the same tasks carry the same tag before and after, and after it is one label with the
     * colour that was picked.
     */
    @Test fun `every task still carries its tag, and it is one label`() = runBlocking {
        val store = store()
        val w = WorkspaceWriter(store, index, "test")
        val list = w.createTopLevel(NodeType.LIST, "L")
        val a = w.addBlock(list, NodeType.TASK, "a")
        val b = w.addBlock(list, NodeType.TASK, "b")
        w.editTask(a) { it.copy(labels = it.labels + "questions") }
        w.editTask(b) { it.copy(labels = it.labels + "Questions" + "reading") }
        store.writeLabels(twice)

        fun carried() = WorkspaceReconciler.read(WorkspaceStore(store.root, ws), now = 0L).let { ix ->
            val names = ix.labels.associate { it.id to it.name.lowercase() }
            ix.nodeLabels.map { it.nodeId to names.getValue(it.labelId) }.toSet()
        }
        val before = carried()
        assertEquals(setOf(a to "questions", b to "questions", b to "reading"), before)

        assertTrue(store.mergeDuplicateLabels())

        assertEquals(before, carried())
        val after = WorkspaceReconciler.read(WorkspaceStore(store.root, ws), now = 0L)
        val q = after.labels.filter { it.name.equals("questions", ignoreCase = true) }
        assertEquals(listOf("$ws:label:questions"), q.map { it.id })
        assertEquals(picked, q.single().color)
        assertEquals(listOf("questions", "reading", "errands").sorted(), after.labels.map { it.name }.sorted())
    }
}
