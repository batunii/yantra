package oracle

import ie.shoonya.yantra.data.filter.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import ie.shoonya.yantra.data.db.*
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.domain.ambientFrame
import ie.shoonya.yantra.ui.calendar.DayItem
import ie.shoonya.yantra.widget.*
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.random.Random

// The smaller rules the iPhone app took on together: each asked of Android's own source.

@Serializable data class PlaceCase(val id: String, val slug: String? = null)
@Serializable data class AbsentCase(val rule: String, val open: List<PlaceCase>, val absent: List<PlaceCase>, val notes: List<String>)

/** Rules that name workspaces by this device's ids, by another's, with and without a slug, nested. */
fun absentCases(n: Int): List<AbsentCase> {
    val r = Random(20270101)
    val slugs = listOf(null, null, "sai/notes", "Sai/Notes", "napkin-studio/Napkin", "someone/else", "caf\u00e9/\u0130x", "", "  ")
    val ids = listOf("", "here-1", "here-2", "other-1", "other-2", "other-3")
    fun clause(): Filter = Filter.InWorkspace(ids.random(r), slugs.random(r))
    fun rule(depth: Int): Filter = when (if (depth == 0) 0 else r.nextInt(5)) {
        1 -> Filter.All(List(r.nextInt(4)) { rule(depth - 1) })
        2 -> Filter.AnyOf(List(r.nextInt(4)) { rule(depth - 1) })
        3 -> Filter.Not(rule(depth - 1))
        4 -> Filter.Done(r.nextBoolean())
        else -> clause()
    }
    return List(n) {
        val open = ids.take(3).filter { r.nextInt(4) > 0 }.map { Place(it, slugs.random(r)) }
        val f = rule(3)
        val absent = f.workspacesAbsent(open)
        AbsentCase(
            FilterJson.encodeToString(Filter.serializer(), f), open.map { PlaceCase(it.id, it.slug) },
            absent.map { PlaceCase(it.workspaceId, it.slug) }, absenceNotes(absent),
        )
    }
}

// ---- the Today widget ----

@Serializable data class TodayDayItem(val kind: String, val id: String, val title: String, val start: String, val end: String, val allDay: Boolean, val task: String? = null)
@Serializable data class TodayRow(val id: String, val due: String? = null, val timed: Boolean = false, val deadline: String? = null)
@Serializable data class TodayCase(
    val today: String, val day: List<TodayDayItem>, val open: List<TodayRow>, val done: List<String>,
    /** `# words`, `! words` for an urgent header, `task id`, or `event key|title|time|ours`. */
    val items: List<String>,
)

/**
 * Days of both kinds of event, some of them begun the evening before, tasks with every sort of date, and
 * what the widget makes of them.
 *
 * `buildRows` asks the clock what day it is, so the tasks it is given are moved to the day this runs on.
 * Nothing that is written down says which day that was.
 */
fun todayCases(n: Int): List<TodayCase> {
    val r = Random(20270102)
    val today = LocalDate.of(2026, 3, 4)
    val moved = java.time.temporal.ChronoUnit.DAYS.between(today, LocalDate.now())
    fun millis(at: LocalDateTime) = at.plusDays(moved).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    return List(n) {
        val rows = List(r.nextInt(6)) { i ->
            val due = if (r.nextInt(4) == 0) null else today.plusDays(r.nextInt(-2, 2).toLong())
            val timed = due != null && r.nextBoolean()
            TodayRow("t$i", due?.let { if (timed) it.atTime(r.nextInt(8, 12), r.nextInt(2) * 30).toString() else it.toString() }, timed,
                if (r.nextInt(3) == 0) today.plusDays(r.nextInt(-2, 2).toLong()).toString() else null)
        }
        val tasks = rows.map { it.id } + listOf("elsewhere")
        val day = List(r.nextInt(7)) { i ->
            val allDay = r.nextInt(4) == 0
            val overnight = !allDay && r.nextInt(8) == 0
            val start = if (allDay) today.atStartOfDay() else if (overnight) today.minusDays(1).atTime(22, 0) else today.atTime(r.nextInt(8, 12), r.nextInt(2) * 30)
            val kind = listOf("event", "event", "device", "task").random(r)
            TodayDayItem(kind, "$kind-$i", listOf("Demo", "", "  ", "Lunch").random(r), start.toString(), start.plusHours(if (allDay) 24 else if (overnight) 4 else 1).toString(), allDay,
                if (kind != "task" && r.nextInt(3) == 0) tasks.random(r) else null)
        }
        val done = List(r.nextInt(3)) { i -> "d$i" }
        fun key(d: TodayDayItem) = if (d.allDay) Long.MIN_VALUE else LocalDateTime.parse(d.start).toLocalTime().toNanoOfDay()
        val items = day.map { d ->
            val start = LocalDateTime.parse(d.start); val end = LocalDateTime.parse(d.end)
            when (d.kind) {
                "event" -> DayItem.Event(d.id, d.title, start, end, d.allDay, null, false, false, forTaskId = d.task, sortKey = key(d))
                "device" -> DayItem.Device(d.id, d.title, start, end, d.allDay, null, color = null, taskId = d.task, eventId = 1, beginUtc = 0, endUtc = 0, sortKey = key(d))
                else -> DayItem.Task(d.id, d.title, start, !d.allDay, false, sortKey = key(d))
            }
        }
        fun nodes(ids: List<String>, done: Boolean) = ids.map { NodeEntity(id = it, parentId = null, type = NodeType.TASK, title = it, rank = "i", done = done, createdAt = 0, updatedAt = 0) }
        val values = rows.flatMap { t ->
            listOfNotNull(
                t.due?.let { PropertyValueEntity(t.id, BuiltIns.DUE_DEF_ID, vDate = millis(if (t.timed) LocalDateTime.parse(it) else LocalDate.parse(it).atStartOfDay()), vBool = t.timed, updatedAt = 0) },
                t.deadline?.let { PropertyValueEntity(t.id, BuiltIns.DEADLINE_DEF_ID, vDate = millis(LocalDate.parse(it).atStartOfDay()), updatedAt = 0) },
            )
        }
        fun made(nodes: List<NodeEntity>) = buildRows(nodes, values, BuiltIns.DUE_DEF_ID, BuiltIns.DEADLINE_DEF_ID, BuiltIns.PRIORITY_DEF_ID, emptyMap(), hideTodayDue = true)
        val shown = rows.mapTo(HashSet()) { it.id }
        val said = groupToday(made(nodes(rows.map { it.id }, false)), made(nodes(done, true)), widgetEvents(items, shown), LocalDate.now(), sittingTimes(items, shown))
        TodayCase(today.toString(), day, rows, done, said.map {
            when (it) {
                is WidgetItem.Header -> (if (it.urgent) "! " else "# ") + it.label
                is WidgetItem.Task -> "task ${it.row.id}"
                is WidgetItem.Event -> "event ${it.event.key}|${it.event.title}|${it.event.time?.toSecondOfDay() ?: ""}|${it.event.ours}"
            }
        })
    }
}

// ---- the always-on focus view ----

@Serializable data class AmbientCase(
    val planned: Int, val remaining: Int, val elapsed: Int, val running: Boolean, val finished: Boolean,
    val numeral: String? = null, val unit: String? = null, val caption: String? = null, val progress: Float? = null, val minute: Int? = null,
)

/** Countdowns and stopwatches, some past their end, some over the hour, and what the view shows of each. */
fun ambientCases(n: Int): List<AmbientCase> {
    val r = Random(20270103)
    return List(n) {
        val planned = if (r.nextInt(3) == 0) 0 else listOf(60, 300, 1500, 1530, 3600, 5400, 10800).random(r)
        val elapsed = if (planned == 0) r.nextInt(0, 9000) else r.nextInt(0, planned + 90)
        val left = if (planned == 0) 0 else planned - elapsed
        val running = r.nextInt(4) != 0; val finished = r.nextInt(12) == 0
        val f = ambientFrame(FocusTimer.State("s", "t", "Write", planned, left, elapsed, running, finished))
        AmbientCase(planned, left, elapsed, running, finished, f?.numeral, f?.unit, f?.caption, f?.progress, f?.minute)
    }
}

fun small(what: String, out: String) {
    val json = when (what) {
        "absent" -> pretty.encodeToString(ListSerializer(AbsentCase.serializer()), absentCases(300))
        "today" -> pretty.encodeToString(ListSerializer(TodayCase.serializer()), todayCases(300))
        "ambient" -> pretty.encodeToString(ListSerializer(AmbientCase.serializer()), ambientCases(400))
        else -> error("no such fixture: $what")
    }
    File(out).writeText(json + "\n")
}
