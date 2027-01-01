package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.DateRel
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.Op
import ie.shoonya.yantra.data.filter.Salience
import ie.shoonya.yantra.data.filter.ViewContext
import ie.shoonya.yantra.ui.components.ChipData
import ie.shoonya.yantra.ui.components.Expected
import ie.shoonya.yantra.ui.components.RowContext
import ie.shoonya.yantra.ui.components.metaContext
import ie.shoonya.yantra.ui.components.metaTaskOf
import ie.shoonya.yantra.ui.format.Clock
import ie.shoonya.yantra.ui.format.MetaKind
import ie.shoonya.yantra.ui.format.MetaPart
import ie.shoonya.yantra.ui.format.MetaRole
import ie.shoonya.yantra.ui.format.MetaTag
import ie.shoonya.yantra.ui.format.MetaTone
import ie.shoonya.yantra.ui.format.PERSONAL_WORKSPACE
import ie.shoonya.yantra.ui.format.RowMetaContext
import ie.shoonya.yantra.ui.format.RowMetaTask
import ie.shoonya.yantra.ui.format.rowMetaParts
import ie.shoonya.yantra.ui.format.rowMetaText
import ie.shoonya.yantra.ui.format.tagsToDrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * The row line's one rule: a square chip is something that needs you — an overdue date, a date
 * that is today, "You" in a shared workspace — and everything else is words.
 */
class RowMetaTest {

    private val today = LocalDate.of(2026, 12, 20)
    private val shared = "ws-team"
    private val ctx = RowMetaContext(today = today, now = LocalTime.of(12, 0), me = "batunii")

    @Before fun clock() { Clock.phone24 = true }

    private fun parts(task: RowMetaTask, context: RowMetaContext = ctx) = rowMetaParts(task, context)
    private fun List<MetaPart>.chips() = filter { it.kind == MetaKind.CHIP }
    private fun List<MetaPart>.words() = filter { it.kind == MetaKind.TEXT }

    @Test
    fun `an overdue date is a crimson chip`() {
        val p = parts(RowMetaTask(due = today.minusDays(2)))
        assertEquals(listOf("18 Dec"), p.chips().map { it.text })
        assertEquals(MetaTone.LATE, p.single().tone)
    }

    @Test
    fun `today is an accent chip, and a time today says its time`() {
        assertEquals(MetaTone.TODAY, parts(RowMetaTask(due = today)).single { it.kind == MetaKind.CHIP }.tone)
        val timed = parts(RowMetaTask(due = today, dueTime = LocalTime.of(14, 0))).single()
        assertEquals("14:00" to MetaTone.TODAY, timed.text to timed.tone)
        // A time that has passed today is late.
        assertEquals(MetaTone.LATE, parts(RowMetaTask(due = today, dueTime = LocalTime.of(9, 0))).single().tone)
    }

    @Test
    fun `on the Week, an hour on another day leads the line as a word, before the list`() {
        val tomorrow = today.plusDays(1)
        val week = ctx.copy(listedUnder = tomorrow, timeOnLine = true)
        val p = parts(RowMetaTask(due = tomorrow, dueTime = LocalTime.of(11, 0), list = "Errands"), week)
        assertEquals(listOf("11:00", "Errands"), p.map { it.text })
        assertTrue(p.chips().isEmpty())
        // Finished, it still says when.
        assertEquals("11:00", parts(RowMetaTask(due = tomorrow, dueTime = LocalTime.of(11, 0), done = true), week).single().text)
        // Elsewhere nothing changes: the day's heading says the day, the hour is the host's.
        assertTrue(parts(RowMetaTask(due = tomorrow, dueTime = LocalTime.of(11, 0)), ctx.copy(listedUnder = tomorrow)).isEmpty())
    }

    @Test
    fun `any other date is words`() {
        val p = parts(RowMetaTask(due = today.plusDays(1)))
        assertEquals(listOf("Tomorrow"), p.words().map { it.text })
        assertTrue(p.chips().isEmpty())
    }

    @Test
    fun `You is a chip only in a shared workspace`() {
        val mine = RowMetaTask(assignee = "BatuNii", workspaceId = shared)
        assertEquals(listOf("You"), parts(mine).chips().map { it.text })
        // In Personal it is always you, so it says nothing.
        assertTrue(parts(mine.copy(workspaceId = PERSONAL_WORKSPACE)).isEmpty())
        // Somebody else is words, wherever they are set.
        assertEquals(listOf("@sai"), parts(mine.copy(assignee = "sai")).words().map { it.text })
        assertEquals(listOf("@sai"), parts(RowMetaTask(assignee = "sai")).words().map { it.text })
    }

    @Test
    fun `chips lead, then the list, then words, then tags`() {
        val p = parts(
            RowMetaTask(
                list = "Errands", listColour = 0xFF00AA88,
                workspaceId = shared, assignee = "batunii",
                due = today.minusDays(1), deadline = today.plusDays(3),
                tags = listOf(MetaTag("home", "home", 0xFF3366CC)),
            )
        )
        assertEquals(listOf("Yesterday", "You", "Errands", "by 23 Dec", "#home"), p.map { it.text })
        assertEquals(listOf(MetaRole.DATE, MetaRole.PERSON), p.chips().map { it.role })
        assertEquals(0xFF3366CC, p.last().colour)
    }

    @Test
    fun `the list's name wears the list's colour and its dot the workspace's`() {
        val list = parts(
            RowMetaTask(list = "Errands", listColour = 0xFF00AA88, workspaceColour = 0xFF8844CC)
        ).single { it.role == MetaRole.LIST }
        assertEquals(0xFF00AA88, list.colour)
        assertEquals(0xFF8844CC, list.dot)
        // One workspace open: no dot, and the name keeps its own colour.
        val alone = parts(RowMetaTask(list = "Errands", listColour = 0xFF00AA88))
            .single { it.role == MetaRole.LIST }
        assertEquals(null, alone.dot)
        assertEquals(0xFF00AA88, alone.colour)
    }

    @Test
    fun `a finished task raises nothing`() {
        val p = parts(RowMetaTask(due = today.minusDays(2), assignee = "batunii", workspaceId = shared, done = true))
        assertTrue(p.chips().isEmpty())
        assertEquals(listOf("18 Dec"), p.map { it.text })
    }

    @Test
    fun `on the Week the heading says the day, unless there is a time or it is late`() {
        val friday = today.plusDays(5)
        val week = ctx.copy(listedUnder = friday)
        assertTrue(parts(RowMetaTask(due = friday), week).isEmpty())
        val todayHeading = ctx.copy(listedUnder = today)
        assertTrue("today's own heading", parts(RowMetaTask(due = today), todayHeading).isEmpty())
        assertEquals("14:00", parts(RowMetaTask(due = today, dueTime = LocalTime.of(14, 0)), todayHeading).single().text)
        // A deadline on the heading's day is the heading's too.
        assertTrue(parts(RowMetaTask(deadline = friday), week).isEmpty())
        assertEquals(MetaTone.LATE, parts(RowMetaTask(due = today.minusDays(1)), todayHeading).single().tone)
    }

    @Test
    fun `the list is not said on its own page, nor a tag the view names`() {
        val task = RowMetaTask(list = "Errands", tags = listOf(MetaTag("work", "work"), MetaTag("home", "home")))
        assertEquals(listOf("#home"), parts(task, ctx.copy(showList = false, hiddenTagIds = setOf("WORK"))).map { it.text })
    }

    @Test
    fun `a running clock takes the date`() {
        assertTrue(parts(RowMetaTask(due = today.minusDays(1)), ctx.copy(showDate = false)).isEmpty())
    }

    @Test
    fun `a notification reads the same line as words`() {
        val p = parts(RowMetaTask(list = "Errands", due = today, tags = listOf(MetaTag("home", "home"))))
        assertEquals("Today · Errands · #home", rowMetaText(p))
    }

    @Test
    fun `a record says where and what, and nothing asks`() {
        val p = parts(
            RowMetaTask(
                list = "Errands", workspaceId = shared, assignee = "batunii", due = today.minusDays(3),
                tags = listOf(MetaTag("home", "home")),
            ),
            ctx.copy(history = true),
        )
        assertEquals(listOf("Errands", "#home"), p.map { it.text })
        assertTrue(p.chips().isEmpty())
    }

    @Test
    fun `a record says the day it was finished, as words after the list`() {
        val p = parts(RowMetaTask(list = "Errands", done = true, doneOn = today, tags = listOf(MetaTag("home", "home"))), ctx.copy(history = true))
        assertEquals(listOf("Errands", "Done ${ie.shoonya.yantra.ui.format.Dates.short(today, today)}", "#home"), p.map { it.text })
        assertTrue(p.chips().isEmpty())
        // Live rows never say it.
        assertTrue(parts(RowMetaTask(list = "Errands", done = true, doneOn = today)).none { it.text.startsWith("Done") })
    }

    // ---- fitting one line ----

    @Test
    fun `trailing tags give way before anything else`() {
        // Widths with 0, 1, 2 tags dropped.
        val widths = listOf(120, 100, 80)
        assertEquals(0, tagsToDrop(2, 130) { widths[it] })
        assertEquals(1, tagsToDrop(2, 100) { widths[it] })
        assertEquals(2, tagsToDrop(2, 90) { widths[it] })
        assertEquals("everything dropped, then ellipsis", 2, tagsToDrop(2, 10) { widths[it] })
    }

    // ---- reading a view ----

    @Test
    fun `Today says no Today, and a list page says no list`() {
        val todayView = RowContext(
            Salience.grammar(
                ViewContext(
                    Filter.All(listOf(Filter.Prop(BuiltIns.DUE_DEF_ID, Op.LTE, dateRel = DateRel.TODAY_END))),
                    singleWorkspace = false,
                )
            ),
            Expected(mapOf(shared to "batunii")),
        )
        val c = todayView.metaContext(emptyList(), shared, timing = false, today = today)
        assertEquals(today, c.listedUnder)
        assertTrue(c.showList)
        assertEquals("batunii", c.me)

        val listPage = RowContext(Salience.grammar(ViewContext(null, singleWorkspace = false)), Expected.NONE)
        val l = listPage.metaContext(emptyList(), shared, timing = false, today = today)
        assertEquals(null, l.listedUnder)
        assertTrue(!l.showList)
    }

    @Test
    fun `a row's facts are read off the chips it already has`() {
        val chips = listOf(
            ChipData(BuiltIns.DUE_DEF_ID, "Today", null, day = today, time = LocalTime.of(9, 30)),
            ChipData(BuiltIns.ASSIGNEE_DEF_ID, "@sai", null, raw = "sai"),
            ChipData("lbl-1", "home", null, isLabel = true),
        )
        val t = metaTaskOf(chips, shared, done = false, list = "Errands")
        assertEquals(today, t.due)
        assertEquals(LocalTime.of(9, 30), t.dueTime)
        assertEquals("sai", t.assignee)
        assertEquals(listOf("home"), t.tags.map { it.name })
    }
}
