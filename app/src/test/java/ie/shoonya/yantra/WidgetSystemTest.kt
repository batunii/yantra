package ie.shoonya.yantra

import ie.shoonya.yantra.widget.EmptyAction
import ie.shoonya.yantra.widget.ListWidgetState
import ie.shoonya.yantra.widget.WidgetDayWorker
import ie.shoonya.yantra.widget.WidgetIntents
import ie.shoonya.yantra.widget.WidgetIntents.Target
import ie.shoonya.yantra.widget.WidgetRefresh
import ie.shoonya.yantra.widget.emptyCopyFor
import ie.shoonya.yantra.widget.footerText
import ie.shoonya.yantra.widget.rowsThatFit
import ie.shoonya.yantra.widget.widgetMetaParts
import ie.shoonya.yantra.ui.format.MetaKind
import ie.shoonya.yantra.widget.WidgetLabel
import ie.shoonya.yantra.widget.WidgetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The pure halves of the widget system: what a tap's PendingIntent is keyed by, when "today" rolls
 * over, and what an empty widget says.
 */
class WidgetSystemTest {

    // ---- PendingIntent identity ----

    @Test
    fun `every row of a list gets its own pending intent`() {
        // The classic bug: rows whose intents differ only in extras collapse into one PendingIntent,
        // and every row opens the same task. The data URI is what keeps them apart.
        val ids = (1..200).map { "task-$it" } + listOf("a/b", "a?b", "a b", "a%2Fb")
        val uris = ids.map { WidgetIntents.uriFor(Target.Node(it, smart = false)) }
        assertEquals(uris.size, uris.toSet().size)
    }

    @Test
    fun `no two kinds of target share a uri`() {
        val targets = listOf(
            Target.Node("x", smart = false),
            Target.Node("x", smart = true),
            Target.Focus,
            Target.App,
            Target.Calendar("2026-12-20"),
            Target.Calendar("2026-12-21"),
            Target.QuickAdd("x", smart = false, widgetId = 7),
            Target.QuickAdd("x", smart = false, widgetId = 8),
            Target.QuickAdd(null, smart = false, widgetId = 0),
            Target.Settings(7),
            Target.Settings(8),
            Target.Configure(7),
        )
        val uris = targets.map(WidgetIntents::uriFor)
        assertEquals(uris.joinToString("\n"), targets.size, uris.toSet().size)
    }

    @Test
    fun `a list and a view with the same id are different taps`() {
        assertNotEquals(
            WidgetIntents.uriFor(Target.Node("same", smart = false)),
            WidgetIntents.uriFor(Target.Node("same", smart = true)),
        )
    }

    // ---- the day turning over ----

    private val dublin = ZoneId.of("Europe/Dublin")

    @Test
    fun `an ordinary evening waits until just after midnight`() {
        val now = LocalDateTime.of(2026, 12, 20, 23, 0).atZone(dublin)
        assertEquals(Duration.ofMinutes(61), WidgetDayWorker.untilNextDay(now))
    }

    @Test
    fun `the short night of a clock change is still midnight, not 24 hours`() {
        // Clocks go forward at 01:00 on 28 March 2027 in Dublin: the day after the 27th starts at
        // 00:00 as usual, so 22:00 on the 27th is still two hours and a minute away.
        val now = LocalDateTime.of(2027, 3, 27, 22, 0).atZone(dublin)
        assertEquals(Duration.ofMinutes(121), WidgetDayWorker.untilNextDay(now))
        // And from noon on the 28th (a 23-hour day) the next midnight is 12h01m away.
        val noon = LocalDateTime.of(2027, 3, 28, 12, 0).atZone(dublin)
        assertEquals(Duration.ofMinutes(12 * 60 + 1), WidgetDayWorker.untilNextDay(noon))
    }

    @Test
    fun `a minute past midnight books the next night, never now`() {
        val now = LocalDateTime.of(2026, 12, 21, 0, 1).atZone(dublin)
        assertEquals(Duration.ofHours(24), WidgetDayWorker.untilNextDay(now))
    }

    // ---- empty and broken states ----

    @Test
    fun `every state that is not good news offers a way out`() {
        for (state in ListWidgetState.entries - ListWidgetState.READY - ListWidgetState.LOADING) {
            for (today in listOf(true, false)) {
                val copy = emptyCopyFor(state, today)
                assertTrue("$state/$today says nothing", copy.line.isNotBlank())
                assertNotNull("$state/$today has no action", copy.action)
            }
        }
    }

    @Test
    fun `an unbound list widget asks for a list, a missing Today opens the app`() {
        assertEquals(EmptyAction.CHOOSE, emptyCopyFor(ListWidgetState.UNBOUND, isToday = false).action)
        assertEquals(EmptyAction.CHOOSE, emptyCopyFor(ListWidgetState.GONE, isToday = false).action)
        assertEquals(EmptyAction.OPEN, emptyCopyFor(ListWidgetState.GONE, isToday = true).action)
        assertEquals(EmptyAction.OPEN, emptyCopyFor(ListWidgetState.NO_WORKSPACE, isToday = true).action)
        assertEquals(EmptyAction.OPEN, emptyCopyFor(ListWidgetState.ERROR, isToday = false).action)
    }

    @Test
    fun `an empty ready list is good news with an add key, and loading draws nothing`() {
        assertEquals(EmptyAction.ADD, emptyCopyFor(ListWidgetState.READY, isToday = true).action)
        assertEquals("", emptyCopyFor(ListWidgetState.LOADING, isToday = true).line)
        assertNull(emptyCopyFor(ListWidgetState.LOADING, isToday = false).action)
    }

    @Test
    fun `widgets watch the tables they read`() {
        for (table in listOf("node", "property_value", "smart_list_def", "event", "label", "node_label")) {
            assertTrue(table, table in WidgetRefresh.WATCHED)
        }
    }

    // ---- fitting rows to the widget ----

    @Test
    fun `rows that fit are drawn whole and the rest are counted`() {
        val heights = listOf(40f, 60f, 40f, 60f)
        assertEquals(4, rowsThatFit(heights, 200f, 30f))
        // 140 fits three rows, but the footer that counts the fourth needs 30 more: two rows.
        assertEquals(2, rowsThatFit(heights, 140f, 30f))
        assertEquals(0, rowsThatFit(heights, 20f, 30f))
        assertEquals(0, rowsThatFit(emptyList(), 100f, 30f))
    }

    @Test
    fun `the footer says what is left out, then what is done`() {
        assertEquals("2 more · 3 done", footerText(2, 3))
        assertEquals("3 done", footerText(0, 3))
        assertEquals("", footerText(0, 0))
    }

    // ---- the meta line (RowMeta's rule, adapted) ----

    private val day = java.time.LocalDate.of(2026, 12, 20)

    private fun row(
        due: java.time.LocalDate? = null, assignee: String? = null,
        labels: List<WidgetLabel> = emptyList(), list: String? = null, workspace: String = "",
    ) = WidgetRow(
        id = "t", title = "T", done = false, inProgress = false,
        dueLabel = null, dueOverdue = false, hasReminder = false,
        deadlineLabel = null, deadlineOverdue = false, deadlinePast = false,
        priorityColor = null, listName = list, listColor = list?.let { 7L }, labels = labels,
        assignee = assignee, workspaceId = workspace, dueDate = due,
    )

    @Test
    fun `the line goes list, date, person, tags, and a late date is a chip`() {
        val r = row(due = day.minusDays(3), assignee = "me", labels = listOf(WidgetLabel("bug", 1L, "bug")), list = "Yantra", workspace = "team")
        val parts = widgetMetaParts(r, me = "ME", listedUnder = null, showList = true, today = day)
        // Chips first: the late date and "You" on a shared task need the reader; the rest is words.
        assertEquals(listOf(MetaKind.CHIP, MetaKind.CHIP), parts.take(2).map { it.kind })
        assertEquals(listOf("Yantra", "bug"), parts.drop(2).map { it.text })
    }

    @Test
    fun `You is only news in a shared workspace, and the Today widget does not repeat today`() {
        val personal = row(due = day, assignee = "me")
        val parts = widgetMetaParts(personal, me = "me", listedUnder = day, showList = false, today = day)
        assertTrue(parts.none { it.kind == MetaKind.CHIP })
    }

    @Test
    fun `no meta, no line`() {
        assertTrue(widgetMetaParts(row(), me = null, listedUnder = null, showList = false, today = day).isEmpty())
    }
}
