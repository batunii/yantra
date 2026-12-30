package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.DueRow
import ie.shoonya.yantra.data.db.RailTask
import ie.shoonya.yantra.data.filter.FilterCompiler
import ie.shoonya.yantra.data.filter.OrderKey
import ie.shoonya.yantra.data.filter.SortBy
import ie.shoonya.yantra.data.filter.SortSpec
import ie.shoonya.yantra.data.filter.TaskOrder
import ie.shoonya.yantra.data.filter.TaskOrdering
import ie.shoonya.yantra.ui.calendar.CalendarBucketer
import ie.shoonya.yantra.ui.calendar.RailBucket
import ie.shoonya.yantra.ui.calendar.railShelves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * One task order across every view (TaskOrder) — asked for on the phone, 2026-12-30, together with
 * the complaint it answers: a list that rearranged itself every time it was opened.
 */
class TaskOrderTest {

    private data class Row(val id: String, val key: OrderKey?)

    private fun ids(rows: List<Row>) = rows.map { it.id }

    private val day = 86_400_000L

    private val rows = listOf(
        Row("plain", OrderKey(false, null, null)),
        Row("low-soon", OrderKey(false, "Low", 1 * day)),
        Row("high-late", OrderKey(false, "High", 9 * day)),
        Row("medium-none", OrderKey(false, "Medium", null)),
        Row("high-soon", OrderKey(false, "high", 2 * day)),
        Row("started", OrderKey(true, null, null)),
    )

    @Test
    fun `priority then date - started first, High before Medium before Low before none, soonest among equals`() {
        assertEquals(
            listOf("started", "high-soon", "high-late", "medium-none", "low-soon", "plain"),
            ids(TaskOrdering.sort(rows, TaskOrder.PRIORITY_THEN_DATE) { it.key }),
        )
    }

    @Test
    fun `date then priority - started first, soonest due first, undated last and by priority`() {
        assertEquals(
            listOf("started", "low-soon", "high-soon", "high-late", "medium-none", "plain"),
            ids(TaskOrdering.sort(rows, TaskOrder.DATE_THEN_PRIORITY) { it.key }),
        )
    }

    @Test
    fun `as written leaves the rows exactly as they came`() {
        assertEquals(ids(rows), ids(TaskOrdering.sort(rows, TaskOrder.AS_WRITTEN) { it.key }))
        assertNull(TaskOrdering.comparator(TaskOrder.AS_WRITTEN))
    }

    @Test
    fun `equals keep file order, so nothing shuffles against its siblings`() {
        val same = (1..8).map { Row("t$it", OrderKey(false, "Medium", 5 * day)) }
        assertEquals(ids(same), ids(TaskOrdering.sort(same, TaskOrder.PRIORITY_THEN_DATE) { it.key }))
        assertEquals(ids(same), ids(TaskOrdering.sort(same, TaskOrder.DATE_THEN_PRIORITY) { it.key }))
    }

    @Test
    fun `sorting is idempotent - a second pass over the result changes nothing`() {
        TaskOrder.entries.forEach { o ->
            val once = TaskOrdering.sort(rows, o) { it.key }
            assertEquals(ids(once), ids(TaskOrdering.sort(once, o) { it.key }))
        }
    }

    @Test
    fun `a priority is read by name, trimmed and in any case, and anything else is none`() {
        assertEquals(0, TaskOrdering.priorityRank(" HIGH "))
        assertEquals(1, TaskOrdering.priorityRank("medium"))
        assertEquals(2, TaskOrdering.priorityRank("Low"))
        assertEquals(3, TaskOrdering.priorityRank("Someday"))
        assertEquals(3, TaskOrdering.priorityRank(null))
    }

    @Test
    fun `an unknown stored choice falls back to the default`() {
        assertEquals(TaskOrder.PRIORITY_THEN_DATE, TaskOrder.from(null))
        assertEquals(TaskOrder.PRIORITY_THEN_DATE, TaskOrder.from("SOMETHING_OLD"))
        assertEquals(TaskOrder.DATE_THEN_PRIORITY, TaskOrder.from("DATE_THEN_PRIORITY"))
    }

    // --- Smart lists: the order goes into the query ---

    @Test
    fun `a smart list sorts started, then the device order, then its own rule, then file order`() {
        val q = FilterCompiler.compile(
            null, null,
            sort = listOf(SortSpec(by = SortBy.TITLE)),
            order = TaskOrder.PRIORITY_THEN_DATE,
        )
        val orderBy = q.sql.substringAfter("ORDER BY")
        val started = orderBy.indexOf("n.in_progress DESC")
        val priority = orderBy.indexOf("WHEN 'high' THEN 0")
        val due = orderBy.indexOf("builtin-due")
        val title = orderBy.indexOf("n.title COLLATE NOCASE")
        val file = orderBy.indexOf("n.parent_id, n.rank, n.id")
        assertTrue(orderBy, started in 0 until priority)
        assertTrue(orderBy, priority < due && due < title && title < file)
        assertEquals(q.sql.count { it == '?' }, q.args.size)
    }

    @Test
    fun `as written leaves a smart list's query as it always was`() {
        assertEquals(
            FilterCompiler.compile(null, null, nowMillis = 0).sql,
            FilterCompiler.compile(null, null, nowMillis = 0, order = TaskOrder.AS_WRITTEN).sql,
        )
    }

    // --- The calendar's day and its shelf ---

    private val dublin = ZoneId.of("Europe/Dublin")

    private fun due(id: String, local: String, hasTime: Boolean, priority: String?) = DueRow(
        nodeId = id, title = id, done = false,
        dueMillis = LocalDateTime.parse(local).atZone(dublin).toInstant().toEpochMilli(),
        hasTime = hasTime, priority = priority,
    )

    @Test
    fun `a day keeps the clock first, and orders its untimed tasks by priority not by title`() {
        val days = CalendarBucketer.bucket(
            events = emptyList(),
            tasks = listOf(
                due("a-low", "2026-12-30T00:00", false, "Low"),
                due("b-none", "2026-12-30T00:00", false, null),
                due("c-high", "2026-12-30T00:00", false, "High"),
                due("z-at-nine", "2026-12-30T09:00", true, null),
            ),
            titles = emptyMap(),
            from = LocalDate.parse("2026-12-30"),
            toExclusive = LocalDate.parse("2026-12-31"),
            zone = dublin,
            order = TaskOrder.PRIORITY_THEN_DATE,
        )
        assertEquals(listOf("z-at-nine", "c-high", "a-low", "b-none"), days.getValue(LocalDate.parse("2026-12-30")).map { it.nodeId })
    }

    @Test
    fun `the shelf of tasks to plan follows the same order`() {
        val today = LocalDate.parse("2026-12-30")
        fun t(id: String, priority: String?) = RailTask(id, id, null, null, 0, priority)
        val shelves = railShelves(
            listOf(t("b", null), t("a", "Low"), t("c", "High")), today, dublin,
            order = TaskOrder.PRIORITY_THEN_DATE,
        )
        assertEquals(listOf("c", "a", "b"), shelves.getValue(RailBucket.UNDATED).map { it.nodeId })
    }
}
