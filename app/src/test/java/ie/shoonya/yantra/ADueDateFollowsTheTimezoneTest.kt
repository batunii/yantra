package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.workspace.Manifest
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.workspace.MappedPage
import ie.shoonya.yantra.data.workspace.PageMapper
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneId

/**
 * "Due 20 December" is a day, not an instant, and the index has to go on meaning that day when the
 * phone lands somewhere else.
 *
 * An all-day due date is stored as the instant its day starts *in the zone the file was read in*,
 * so it depends on where you are. Two things kept that from following you: the in-memory cache of
 * mapped pages was validated by file identity alone (a file that has not changed has not changed),
 * and nothing rebuilt the index when the zone did. After a flight the same task read as due a day
 * early or late against "today" — and its "9am on the day" reminder, which is that instant minus an
 * offset, was armed for 9am in the zone left behind.
 */
class ADueDateFollowsTheTimezoneTest {

    @get:Rule val tmp = TemporaryFolder()

    private val dublin = ZoneId.of("Europe/Dublin")
    private val newYork = ZoneId.of("America/New_York")
    private val day = LocalDate.of(2026, 12, 20)

    private fun store(): WorkspaceStore {
        val root = tmp.newFolder("ws")
        val store = WorkspaceStore(root, "")
        store.writeManifest(Manifest(name = "Personal", createdAt = 1_788_000_000_000L))
        root.resolve("pages").mkdirs()
        root.resolve("pages/aaaaaaaa-0000-0000-0000-000000000001.md").writeText(
            "---\nid: aaaaaaaa-0000-0000-0000-000000000001\ntype: list\ntitle: L\n" +
                "modified_at: 2026-09-24T09:00:00.000Z\ndevice: d\n---\n" +
                "- [ ] Pay the invoice ^bbbbbbbb-0000-0000-0000-000000000002 due:2026-12-20\n"
        )
        return store
    }

    private fun dueOf(index: ie.shoonya.yantra.data.workspace.WorkspaceIndex): Long =
        index.values.single { it.defId == BuiltIns.DUE_DEF_ID }.vDate!!

    private fun midnight(zone: ZoneId) = day.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun `an all-day date is the start of its day in the zone it was read in`() {
        val page = PageCodec.decode(
            "---\nid: p\ntype: list\ntitle: L\nmodified_at: 2026-09-24T09:00:00.000Z\n---\n" +
                "- [ ] x ^t1 due:2026-12-20\n"
        )
        val inDublin = PageMapper.toRows(page, "", dublin).values.single().vDate
        val inNewYork = PageMapper.toRows(page, "", newYork).values.single().vDate
        assertEquals(midnight(dublin), inDublin)
        assertEquals(midnight(newYork), inNewYork)
        assertNotEquals(inDublin, inNewYork)
    }

    private fun newCache() =
        HashMap<String, Pair<PageDoc, MappedPage>>()

    /** The defect: a rebuild after the zone moved handed back the rows made before it. */
    @Test
    fun `a cached mapping is not reused in another zone`() {
        val store = store()
        val cache = newCache()

        val before = WorkspaceReconciler.read(store, 1L, dublin, cache)
        val after = WorkspaceReconciler.read(store, 1L, newYork, cache)

        assertEquals(midnight(dublin), dueOf(before))
        assertEquals("the due date is still Dublin's midnight", midnight(newYork), dueOf(after))
    }

    @Test
    fun `the same zone still reuses what it mapped`() {
        val store = store()
        val cache = newCache()
        WorkspaceReconciler.read(store, 1L, dublin, cache)
        val first = cache.values.single().second
        WorkspaceReconciler.read(store, 1L, dublin, cache)
        assertSame("a second read in the same zone should hit the cache", first, cache.values.single().second)
    }
}
