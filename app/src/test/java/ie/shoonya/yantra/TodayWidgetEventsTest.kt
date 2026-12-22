package ie.shoonya.yantra

import ie.shoonya.yantra.ui.calendar.DayItem
import ie.shoonya.yantra.widget.WidgetEvent
import ie.shoonya.yantra.widget.WidgetItem
import ie.shoonya.yantra.widget.WidgetRow
import ie.shoonya.yantra.widget.groupToday
import ie.shoonya.yantra.widget.mergeToday
import ie.shoonya.yantra.widget.sittingTimes
import ie.shoonya.yantra.widget.widgetEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * The Today widget lists today's events with its tasks, the way the Week's Today does: all-day
 * first, then by clock with timed tasks in among them, then the tasks with no time. Fixtures are
 * invented.
 */
class TodayWidgetEventsTest {

    private val today = LocalDate.of(2026, 3, 4)

    private fun task(
        id: String,
        at: LocalTime? = null,
        due: LocalDate? = today,
        overdue: Boolean = false,
    ) = WidgetRow(
        id = id, title = id, done = false, inProgress = false,
        dueLabel = if (overdue) "2 Mar" else null, dueOverdue = overdue, hasReminder = false,
        deadlineLabel = null, deadlineOverdue = false, deadlinePast = false,
        priorityColor = null, listName = null,
        dueDate = due, dueTime = at,
    )

    private fun event(id: String, at: LocalTime?, ours: Boolean = true) = WidgetEvent(id, id, at, ours)

    private fun ours(
        id: String, at: LocalTime?, forTask: String? = null, cancelled: Boolean = false,
    ) = DayItem.Event(
        nodeId = id, title = id,
        start = today.atTime(at ?: LocalTime.MIDNIGHT),
        end = today.atTime(at ?: LocalTime.MIDNIGHT).plusHours(if (at == null) 24 else 1),
        allDay = at == null, location = null, repeating = false, cancelled = cancelled,
        forTaskId = forTask,
        sortKey = at?.toNanoOfDay() ?: Long.MIN_VALUE,
    )

    private fun theirs(id: Long, title: String, at: LocalTime?, noteTask: String? = null) = DayItem.Device(
        nodeId = "device:$id", title = title,
        start = today.atTime(at ?: LocalTime.MIDNIGHT),
        end = today.atTime(at ?: LocalTime.MIDNIGHT).plusHours(1),
        allDay = at == null, location = null, color = null, taskId = noteTask,
        eventId = id, beginUtc = 0L, endUtc = 0L,
        sortKey = at?.toNanoOfDay() ?: Long.MIN_VALUE,
    )

    private fun dueTask(id: String) = DayItem.Task(
        nodeId = id, title = id, at = today.atTime(9, 0), hasTime = true, done = false,
        sortKey = LocalTime.of(9, 0).toNanoOfDay(),
    )

    private fun ids(items: List<WidgetItem>): List<String> = items.map {
        when (it) {
            is WidgetItem.Header -> "[${it.label}]"
            is WidgetItem.Task -> it.row.id
            is WidgetItem.Event -> it.event.key
        }
    }

    // ---- the order ----

    @Test
    fun `all-day first, then events and timed tasks by the clock, then untimed tasks in view order`() {
        val merged = mergeToday(
            tasks = listOf(task("loose-b"), task("call", at = LocalTime.of(14, 0)), task("loose-a")),
            events = listOf(event("holiday", null), event("demo", LocalTime.of(9, 30)), event("lunch", LocalTime.of(13, 0))),
            today = today,
        )
        assertEquals(listOf("holiday", "demo", "lunch", "call", "loose-b", "loose-a"), ids(merged))
    }

    @Test
    fun `an event comes before a task at the same minute`() {
        val merged = mergeToday(
            tasks = listOf(task("prep", at = LocalTime.of(10, 0))),
            events = listOf(event("standup", LocalTime.of(10, 0))),
            today = today,
        )
        assertEquals(listOf("standup", "prep"), ids(merged))
    }

    @Test
    fun `a task's time counts only when it is due today`() {
        // Due tomorrow at 08:00 but in Today by its deadline: 08:00 is not a time in this day.
        val merged = mergeToday(
            tasks = listOf(task("later", at = LocalTime.of(8, 0), due = today.plusDays(1))),
            events = listOf(event("demo", LocalTime.of(9, 30))),
            today = today,
        )
        assertEquals(listOf("demo", "later"), ids(merged))
    }

    @Test
    fun `an untimed task with a sitting is filed at the sitting's hour`() {
        val merged = mergeToday(
            tasks = listOf(task("write")),
            events = listOf(event("demo", LocalTime.of(9, 30)), event("review", LocalTime.of(16, 0))),
            today = today,
            sittings = mapOf("write" to LocalTime.of(11, 0)),
        )
        assertEquals(listOf("demo", "write", "review"), ids(merged))
    }

    // ---- the sections ----

    @Test
    fun `events sit in TODAY, never under OVERDUE`() {
        val items = groupToday(
            rows = listOf(task("late", overdue = true, due = today.minusDays(2)), task("now")),
            events = listOf(event("demo", LocalTime.of(9, 30))),
            today = today,
        )
        assertEquals(listOf("[OVERDUE · 1]", "late", "[TODAY]", "demo", "now"), ids(items))
    }

    @Test
    fun `an event alone is enough to make TODAY a section beside OVERDUE`() {
        val items = groupToday(
            rows = listOf(task("late", overdue = true, due = today.minusDays(2))),
            events = listOf(event("demo", LocalTime.of(9, 30))),
            today = today,
        )
        assertEquals(listOf("[OVERDUE · 1]", "late", "[TODAY]", "demo"), ids(items))
    }

    @Test
    fun `with no overdue work there are no headers, and done still comes last`() {
        val done = task("finished").copy(done = true)
        val items = groupToday(
            rows = listOf(task("now")),
            done = listOf(done),
            events = listOf(event("demo", LocalTime.of(9, 30))),
            today = today,
        )
        assertEquals(listOf("demo", "now", "[DONE · 1]", "finished"), ids(items))
    }

    @Test
    fun `a day of only events is still a day with something on it`() {
        val items = groupToday(rows = emptyList(), events = listOf(event("demo", LocalTime.of(9, 30))), today = today)
        assertEquals(listOf("demo"), ids(items))
    }

    // ---- out of the bucketer's day ----

    @Test
    fun `ours and theirs both come through, theirs marked as not ours`() {
        val events = widgetEvents(
            listOf(ours("lunch", LocalTime.of(13, 0)), theirs(7, "Demo", LocalTime.of(9, 30)), ours("holiday", null)),
            shown = emptySet(),
        )
        assertEquals(listOf("holiday", "device:7", "lunch"), events.map { it.key })
        assertNull(events[0].time)
        assertFalse(events[1].ours)
        assertTrue(events[2].ours)
        assertEquals(LocalTime.of(9, 30), events[1].time)
    }

    @Test
    fun `tasks in the day are not events, and a cancelled one is an absence`() {
        val events = widgetEvents(
            listOf(dueTask("t1"), ours("gone", LocalTime.of(11, 0), cancelled = true), ours("kept", LocalTime.of(12, 0))),
            shown = emptySet(),
        )
        assertEquals(listOf("kept"), events.map { it.key })
    }

    @Test
    fun `a sitting for a shown task folds into the task, one for a task not shown stays`() {
        val day = listOf(
            ours("sit-a", LocalTime.of(11, 0), forTask = "a"),
            ours("sit-a2", LocalTime.of(15, 0), forTask = "a"),
            ours("sit-b", LocalTime.of(12, 0), forTask = "b"),
        )
        assertEquals(listOf("sit-b"), widgetEvents(day, shown = setOf("a")).map { it.key })
        assertEquals(mapOf("a" to LocalTime.of(11, 0)), sittingTimes(day, shown = setOf("a")))
    }

    @Test
    fun `a meeting whose note is a shown task is drawn once, as the task`() {
        val day = listOf(theirs(3, "Review", LocalTime.of(10, 0), noteTask = "note"), theirs(4, "Sync", LocalTime.of(11, 0)))
        assertEquals(listOf("device:4"), widgetEvents(day, shown = setOf("note")).map { it.key })
        assertEquals(listOf("device:3", "device:4"), widgetEvents(day, shown = emptySet()).map { it.key })
    }
}
