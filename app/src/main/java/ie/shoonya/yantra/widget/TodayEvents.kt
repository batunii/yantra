package ie.shoonya.yantra.widget

import ie.shoonya.yantra.ui.calendar.DayItem
import java.time.LocalDate
import java.time.LocalTime

/**
 * Something that happens today, as the Today widget lists it: an event of yours, or a meeting of
 * somebody else's read from the phone's calendars.
 *
 * Glance-free, like [WidgetRow]. It has no done state — it happens; it is not finished — so it is
 * drawn with a small ring where a task's glyph would be, the time first, and the title quieter when
 * it is not [ours]: the Week page's `HappeningLine`, at widget scale.
 */
data class WidgetEvent(
    /** The node id of one of ours; `device:<instance>` for one of theirs. Only used as a key. */
    val key: String,
    val title: String,
    /** When it starts, in local time. Null for an all-day event, which prints no time at all. */
    val time: LocalTime?,
    val ours: Boolean,
)

/**
 * Pure: today's happenings, out of the bucketer's day — the same [DayItem]s the Week's Today is drawn
 * from, so the two agree on what is on and in what order (all-day first, then by clock).
 *
 * [shown] is the ids of the task rows the widget is already drawing. A happening that *is* one of
 * them stands aside, so one thing is one line:
 *
 *  - a sitting booked for a shown task is folded into the task, as the Week folds it
 *    (`withSittingsFolded`) — the task is the thing to do, the sitting only when;
 *  - a meeting a shown task is the note for is drawn once, as the task, because the task can be
 *    ticked from here and the meeting cannot.
 *
 * Tasks in [day] are ignored: the widget's tasks come from the Today view's own rule, not from due
 * dates, and the bucketer is only asked about them so that notes can claim their meetings.
 */
internal fun widgetEvents(day: List<DayItem>, shown: Set<String>): List<WidgetEvent> =
    day.sortedBy { it.sortKey }.mapNotNull { item ->
        when (item) {
            is DayItem.Task -> null
            is DayItem.Event -> when {
                item.cancelled -> null
                item.forTaskId != null && item.forTaskId in shown -> null
                else -> WidgetEvent(
                    key = item.nodeId,
                    title = item.title.ifBlank { "Untitled" },
                    time = if (item.allDay) null else item.start.toLocalTime(),
                    ours = true,
                )
            }
            is DayItem.Device -> if (item.taskId != null && item.taskId in shown) null else WidgetEvent(
                key = item.nodeId,
                title = item.title.ifBlank { "Untitled" },
                time = if (item.allDay) null else item.start.toLocalTime(),
                ours = false,
            )
        }
    }

/**
 * Pure: the earliest timed sitting today for each shown task — the hour the Week gives an untimed
 * task that has been booked, so the widget files it at the same place in the day.
 */
internal fun sittingTimes(day: List<DayItem>, shown: Set<String>): Map<String, LocalTime> =
    day.filterIsInstance<DayItem.Event>()
        .filter { !it.allDay && !it.cancelled && it.forTaskId != null && it.forTaskId in shown }
        .groupBy { it.forTaskId!! }
        .mapValues { (_, s) -> s.minOf { it.start }.toLocalTime() }

/**
 * Pure: today's tasks and today's happenings as one list, in the order the Week's Today reads.
 *
 * All-day events first, then everything with a time by its time — events and timed tasks together,
 * an event before a task at the same minute — then the tasks with no time, in the view's own order.
 * Interleaved rather than a block of events on top, because that is how the Week draws Today: the
 * day reads top to bottom as it happens, and a 15:00 task above a 09:30 meeting would read as if the
 * page had lost track of the clock.
 *
 * A task's time counts only when it is due *today*: the Today view can hold a task whose deadline
 * is today and whose due date is not, and that time is not a time in this day.
 */
internal fun mergeToday(
    tasks: List<WidgetRow>,
    events: List<WidgetEvent>,
    today: LocalDate,
    sittings: Map<String, LocalTime> = emptyMap(),
): List<WidgetItem> {
    fun key(e: WidgetEvent): Long = e.time?.toNanoOfDay() ?: Long.MIN_VALUE
    fun key(t: WidgetRow): Long {
        val own = t.dueTime?.takeIf { t.dueDate == today }
        return (own ?: sittings[t.id])?.toNanoOfDay() ?: Long.MAX_VALUE
    }
    // Events first into a stable sort: that is what puts a meeting above a task at the same minute.
    val keyed = events.map { key(it) to WidgetItem.Event(it) } + tasks.map { key(it) to WidgetItem.Task(it) }
    return keyed.sortedBy { it.first }.map { it.second }
}
