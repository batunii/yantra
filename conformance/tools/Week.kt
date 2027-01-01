package oracle

// The week Home, asked of Android's `WeekModel` and `RailBuckets` over random days: which lines are on
// the page, in what order, and what the strip and the headings say.

import ie.shoonya.yantra.data.db.RailTask
import ie.shoonya.yantra.data.filter.TaskOrder
import ie.shoonya.yantra.ui.calendar.*
import ie.shoonya.yantra.ui.format.Dates
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@Serializable data class WeekItem(
    val day: String, val kind: String, val id: String, val title: String, val minute: Int, val sortKey: Long,
    val done: Boolean = false, val hasTime: Boolean = false, val allDay: Boolean = false,
    val forTaskId: String? = null,
)
@Serializable data class WeekPending(val key: Long, val section: String?, val title: String, val nodeId: String?)
/** A task as the rail reads it, in the order its query gives: last changed first. */
@Serializable data class WeekLoose(
    val id: String, val title: String, val due: String?, val deadline: String?,
    val priority: String? = null, val started: Boolean = false,
)
@Serializable data class WeekPlace(val week: String, val day: String?)
/** What was at the top of the screen: the first line showing, and the run of lines near the edge. */
@Serializable data class WeekTop(val first: Int, val from: Int, val count: Int)
@Serializable data class WeekCase(
    val today: String,
    val opened: String?,
    val items: List<WeekItem>,
    val pending: List<WeekPending>,
    val tasks: List<WeekLoose>,
    /** The phone's task order (`TaskOrder`), and every shelf of the calendar's rail in it. */
    val order: String,
    val shelves: Map<String, List<String>>,
    val lines: List<String>,
    val someday: List<String>,
    val heads: List<Int>,
    val weeks: List<Int>,
    val asked: List<String>,
    val top: List<WeekTop>,
    val places: List<WeekPlace?>,
    val window: List<String>,
    val left: String?,
    val open: List<String>,
    val names: List<String>,
    val withoutSat: List<String>,
)

private fun line(l: PageLine): String = when (l) {
    is PageLine.Dated -> l.key + ((l.item as? DayItem.Task)?.let { "|${it.hasTime}|${it.at.hour * 60 + it.at.minute}" } ?: "")
    else -> l.key
}

fun weekCases(count: Int): List<WeekCase> {
    val d = Dice(20261231)
    Locale.setDefault(Locale.US)
    return (0 until count).map {
        val today = LocalDate.of(2026, 12, 24).plusDays(d.pick(0, 0, 1, 3, 4, 7, 9, -100).toLong())
        val window = weekWindow(today)
        fun near() = today.plusDays(d.pick(0, 0, 0, 1, -1, 2, 5, 8, -7, -14, -15, 20, 119, 130).toLong())
        val ids = listOf("a", "b", "c", "d", "e", "f")
        val items = List(d.int(14)) {
            val kind = d.pick("task", "task", "task", "event", "event", "device")
            val allDay = d.chance(25)
            val minute = d.int(24) * 60 + d.pick(0, 15, 30)
            val hasTime = d.chance(45)
            val key = when {
                kind == "task" -> if (hasTime) minute.toLong() else Long.MAX_VALUE
                allDay -> Long.MIN_VALUE
                else -> minute.toLong()
            }
            WeekItem(
                day = near().toString(),
                kind = kind,
                id = if (kind == "device") "device:" + d.int(9) else d.pick(*ids.toTypedArray()) + if (kind == "event") "e" else "",
                title = d.pick("Call", "call", "Zed", "éclair", "Éclair", "a", "B", "\uFF21", "\uD835\uDC00"),
                minute = minute, sortKey = key,
                done = kind == "task" && d.chance(30),
                hasTime = kind == "task" && hasTime,
                allDay = kind != "task" && allDay,
                forTaskId = if (kind == "event" && d.chance(50)) d.pick(*ids.toTypedArray()) else null,
            )
        }
        fun item(i: WeekItem): DayItem {
            val start = LocalDate.parse(i.day).atTime(i.minute / 60, i.minute % 60)
            return when (i.kind) {
                "task" -> DayItem.Task(i.id, i.title, start, i.hasTime, i.done, null, i.sortKey)
                "event" -> DayItem.Event(i.id, i.title, start, start.plusHours(1), i.allDay, null, false, false, i.forTaskId, null, null, i.sortKey)
                else -> DayItem.Device(i.id, i.title, start, start.plusHours(1), i.allDay, null, color = null,
                    repeating = false, uid = null, eventId = 0, beginUtc = 0, endUtc = 0, sortKey = i.sortKey)
            }
        }
        val days: CalendarDays = items.groupBy { LocalDate.parse(it.day) }.mapValues { (_, v) -> v.map(::item) }
        val pending = List(d.pick(0, 0, 1, 2)) {
            WeekPending(it.toLong(), if (d.chance(70)) near().toString() else null, "typed $it", if (d.chance(60)) d.pick(*ids.toTypedArray()) else null)
        }
        val tasks = List(d.int(7)) {
            WeekLoose(
                ids[it], d.pick("Call", "call", "Zed", "éclair", "Éclair", "B", "a", "İ", "\uFF21", "\uD835\uDC00"),
                if (d.chance(30)) near().toString() else null, if (d.chance(20)) near().toString() else null,
                if (d.chance(50)) d.pick("High", "high ", "Medium", "Low", "Soon") else null, d.chance(20),
            )
        }
        val rail = tasks.map {
            fun millis(day: String?) = day?.let { s -> LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }
            RailTask(it.id, it.title, millis(it.due), millis(it.deadline), 0, it.priority, it.started)
        }
        val opened = if (d.chance(30)) near() else null
        val written = pending.map { PendingLine(it.key, it.section?.let(LocalDate::parse), it.title, it.nodeId) }
        val lines = dayLines(window, days, written, today, opened)
        val order = d.pick(*TaskOrder.entries.toTypedArray())
        val shelves = railShelves(rail, today, ZoneOffset.UTC, order = order)
        val loose = shelves[RailBucket.UNDATED].orEmpty()
        val someday = somedayLines(loose, written)
        val asked = listOf(today, near(), near(), today.minusWeeks(1))
        val top = List(3) { WeekTop(d.int(lines.size + 2), d.int(lines.size.coerceAtLeast(1)), d.int(3)) }
        WeekCase(
            today.toString(), opened?.toString(), items, pending, tasks,
            order.name, shelves.entries.associate { (k, v) -> k.name to v.map { it.nodeId } },
            lines.map(::line), someday.map(::line),
            asked.map { headIndex(lines, it) }, asked.map { weekIndex(lines, mondayOf(it)) },
            asked.map { it.toString() }, top,
            top.map { t ->
                placeInView(lines.getOrNull(t.first), lines.drop(t.from).take(t.count))?.let { p -> WeekPlace(p.week.toString(), p.day?.toString()) }
            },
            listOf(window.first().toString(), window.last().toString(), window.size.toString()),
            leftToday(days[today].orEmpty()),
            window.filter { hasOpen(days[it].orEmpty()) }.map { it.toString() },
            asked.map { day ->
                val week = weekOf(day)
                "${monthTitle(week, today)}/${weekName(week, today)}/${Dates.weekSpan(week)}/${Dates.dayName(day, today)}/${Dates.besideName(day, today)}"
            },
            withoutSatTasks(days[today].orEmpty()).map { it.nodeId },
        )
    }
}
