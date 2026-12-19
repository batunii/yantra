package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.workspace.Manifest
import ie.shoonya.yantra.data.workspace.SmartListDef
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.ZoneId

/**
 * A smart list's icon is kept where a list's is: `icon:` in the front matter of its own page.
 *
 * Nothing new is stored and no table changed — the page of a smart list is a page, and the rule
 * lives in a separate file beside it. What these pin is that the two stay separate: the icon gets
 * to the index, and rewriting the rule (which is every "Save" in the builder) leaves it alone.
 */
class ASmartListWearsItsIconTest {

    @get:Rule val tmp = TemporaryFolder()

    private val id = "bbbbbbbb-0000-0000-0000-000000000001"
    private val rule = """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"done","value":false}]}"""

    private fun store(): WorkspaceStore {
        val store = WorkspaceStore(tmp.newFolder("ws"), "")
        store.writeManifest(Manifest(name = "Personal", createdAt = 1_788_000_000_000L))
        store.writePage(
            PageDoc(
                id = id, type = NodeType.SMART_LIST, parent = null, title = "This week",
                modifiedAt = Instant.ofEpochMilli(1_788_000_000_000L), device = null, blocks = emptyList(),
                icon = "🗓️", color = "Blue",
            )
        )
        store.writeSmartList(SmartListDef(nodeId = id, filterJson = rule))
        return store
    }

    @Test
    fun `the icon is in the file, and comes back out of it`() {
        val store = store()
        val page = store.readPage(id)!!
        assertEquals("🗓️", page.icon)
        assertEquals(NodeType.SMART_LIST, page.type)
        val file = tmp.root.walkTopDown().first { it.name == "$id.md" }.readText()
        assertTrue(file, "icon: 🗓️" in file)
    }

    @Test
    fun `the index row a screen draws from carries it`() {
        val index = WorkspaceReconciler.read(store(), 1L, ZoneId.of("Europe/Dublin"))
        val node = index.nodes.single { it.id == id }
        assertEquals("🗓️", node.icon)
        assertEquals("Blue", node.color)
        assertEquals(rule, index.smartLists.single { it.nodeId == id }.filterJson)
    }

    @Test
    fun `saving a new rule leaves the icon where it was`() {
        val store = store()
        val newer = """{"kind":"all","filters":[{"kind":"type","value":"task"},{"kind":"in_progress","value":true}]}"""
        store.writeSmartList(SmartListDef(nodeId = id, filterJson = newer))
        val index = WorkspaceReconciler.read(store, 2L, ZoneId.of("Europe/Dublin"))
        assertEquals("🗓️", index.nodes.single { it.id == id }.icon)
        assertEquals(newer, index.smartLists.single().filterJson)
    }

    @Test
    fun `taking the icon off takes the line out of the file`() {
        val store = store()
        store.writePage(store.readPage(id)!!.copy(icon = null))
        assertEquals(null, store.readPage(id)!!.icon)
        assertEquals(null, WorkspaceReconciler.read(store, 3L, ZoneId.of("Europe/Dublin")).nodes.single { it.id == id }.icon)
    }
}
