package oracle

// The day's hours, asked of Android's own code: what a finger does to a block and what letting go
// writes (`TimelineView.kt`, `CalendarViewModel.kt`), what is a block and what is in the strip above
// (`TimelineLayout.kt`), and what the tray under the day says (`RailBuckets.kt`, `TaskRail.kt`).

import ie.shoonya.yantra.data.db.RailTask
import ie.shoonya.yantra.data.filter.TaskOrder
import ie.shoonya.yantra.data.format.*
import ie.shoonya.yantra.ui.calendar.*
import kotlinx.serialization.Serializable
import oracle.timeline.*
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** One drag: the block as drawn, where it was held, how far it went, and the page's lines after. */
@Serializable data class DragCase(
    val zone: String, val day: String, val lines: List<String>, val id: String,
    val start: Int, val end: Int, val grab: String, val by: Int,
    val moved: List<Int>, val landed: List<Int>, val after: List<String>,
)
/** One sitting put down for a task, and the page's lines after. */
@Serializable data class SitCase(val lines: List<String>, val task: String, val start: String, val minutes: Int, val after: List<String>)
@Serializable data class DayThing(
    val kind: String, val id: String, val start: String, val end: String, val allDay: Boolean, val hasTime: Boolean, val duration: Int?,
)
/** One day's things: the strip above the hours, and each block as id, minutes and columns. */
@Serializable data class DayCase(val day: String, val things: List<DayThing>, val strip: List<String>, val blocks: List<List<String>>)
@Serializable data class TrayTask(val id: String, val title: String, val due: String?, val deadline: String?, val priority: String?, val started: Boolean)
@Serializable data class TrayCase(
    val today: String, val day: String, val order: String, val tasks: List<TrayTask>,
    val shelves: Map<String, List<String>>, val chips: List<String>, val empty: Map<String, String>,
)
@Serializable data class TimelineCases(val drags: List<DragCase>, val sits: List<SitCase>, val days: List<DayCase>, val trays: List<TrayCase>)

private fun encoded(blocks: List<Block>) = blocks.map { PageCodec.encodeBlock(it) }

private fun page(blocks: List<Block>) = PageDoc(
    id = "list", type = "list", parent = null, title = "List", modifiedAt = java.time.Instant.EPOCH, device = null, blocks = blocks,
)

fun timelineCases(count: Int): TimelineCases {
    val d = Dice(20270101)
    Locale.setDefault(Locale.US)
    fun two(n: Int) = n.toString().padStart(2, '0')
    fun clock(minute: Int) = "${two(minute / 60)}:${two(minute % 60)}"

    val drags = List(count) {
        val zone = ZoneId.of(d.pick("UTC", "Europe/Dublin", "Asia/Kolkata", "America/New_York"))
        // Two of the days have an hour missing or twice in Dublin.
        val day = LocalDate.parse(d.pick("2027-01-04", "2027-03-28", "2026-10-25", "2027-07-01"))
        val from = d.int(1420)
        val length = d.pick(0, 5, 15, 20, 30, 45, 50, 60, 90, 95, 240).coerceAtMost(1439 - from)
        val task = d.chance(45)
        val at = day.atTime(from / 60, from % 60)
        val tail = d.pick("", " #work", " !High", " col:Teal", " @sai")
        val line = if (task) {
            val utc = at.atZone(zone).toInstant().toString()
            val span = if (length > 0) "/PT${length}M" else ""
            PageCodec.encodeBlock(TaskRef(
                id = "x", title = "Draft", due = DueSpec(DueValue.At(java.time.Instant.parse(utc)),
                    reminders = d.pick(listOf(), listOf(0), listOf(60, 0)),
                    duration = if (span.isEmpty()) null else Duration.ofMinutes(length.toLong())),
                labels = if (tail == " #work") listOf("work") else emptyList(), priority = if (tail == " !High") "High" else null,
            ))
        } else "@ ${day}T${clock(from)}/PT${length}M Standup ^x" + (if (tail == " col:Teal") tail else "")
        val before = listOf("- [ ] one ^a", line, "a note", "- [x] two ^b").map { PageCodec.decodeBlock(it) }
        val block = (from to maxOf(from + length, from + TimelineLayout.MIN_BLOCK_MINUTES).coerceAtMost(TimelineLayout.MINUTES_IN_DAY))
        val grab = d.pick(Grab.MOVE, Grab.MOVE, Grab.TOP, Grab.BOTTOM)
        val by = d.pick(d.int(60) - 30, d.int(400) - 200, d.int(3000) - 1500, 0)
        val held = DragState("x", block.first, block.second, grab)
        // A block that starts in the day's last twenty minutes is shorter than the shortest, and
        // stretching one is an argument error on Android: asked only where it has an answer.
        val fits = block.second - block.first >= TimelineLayout.MIN_BLOCK_MINUTES
        val moved = if (fits || grab == Grab.MOVE) held.stretched(by) else held
        val landed = if (fits || grab == Grab.MOVE) moved.snapped() else held
        val model = CalendarModel(page(before), zone)
        model.spanTo("x", day.atStartOfDay().plusMinutes(landed.startMinute.toLong()), day.atStartOfDay().plusMinutes(landed.endMinute.toLong()))
        DragCase(zone.id, day.toString(), encoded(before), "x", block.first, block.second, grab.name, if (fits || grab == Grab.MOVE) by else 0,
            listOf(moved.startMinute, moved.endMinute), listOf(landed.startMinute, landed.endMinute), encoded(model.page.blocks))
    }

    val sits = List(count / 5) {
        val lines = listOf("- [ ] one ^a", "  - [ ] under it ^c", "@ 2027-01-04T09:00/PT1H Standup ^e", "- [ ] two ^b", "a note")
        val task = d.pick("a", "b", "c")
        val start = LocalDate.parse("2027-01-04").atTime(d.int(24), d.pick(0, 15, 30, 45))
        val minutes = d.pick(15, 30, 60, 75, 240)
        val model = CalendarModel(page(lines.map { PageCodec.decodeBlock(it) }), ZoneOffset.UTC)
        model.createSitting(task, start, Duration.ofMinutes(minutes.toLong()))
        SitCase(encoded(lines.map { PageCodec.decodeBlock(it) }), task, start.toString(), minutes, encoded(model.page.blocks))
    }

    val days = List(count / 3) {
        val day = LocalDate.parse("2027-01-04")
        val things = List(d.int(9)) { n ->
            val kind = d.pick("task", "task", "event", "event", "device")
            val start = day.plusDays(d.pick(0, 0, 0, 0, -1).toLong()).atTime(d.int(24), d.pick(0, 15, 30, 50))
            val minutes = d.pick(0, 10, 30, 60, 60, 120, 600, 1500)
            val end = if (d.chance(10)) day.plusDays(1).atStartOfDay() else start.plusMinutes(minutes.toLong())
            DayThing(kind, "$kind$n", start.toString(), maxOf(start, end).toString(), kind != "task" && d.chance(25),
                kind == "task" && d.chance(60), if (kind == "task" && minutes > 0) minutes else null)
        }
        val items = things.map {
            val start = java.time.LocalDateTime.parse(it.start)
            val end = java.time.LocalDateTime.parse(it.end)
            when (it.kind) {
                "task" -> DayItem.Task(it.id, it.id, start, it.hasTime, false, it.duration, 0)
                "event" -> DayItem.Event(it.id, it.id, start, end, it.allDay, null, false, false, null, null, null, 0)
                else -> DayItem.Device(it.id, it.id, start, end, it.allDay, null, color = null, repeating = false,
                    uid = null, eventId = 0, beginUtc = 0, endUtc = 0, sortKey = 0)
            }
        }
        val laid = TimelineLayout.forDay(items, day)
        DayCase(day.toString(), things, laid.allDay.map { it.nodeId }, laid.blocks.map {
            listOf(it.item.nodeId, "${it.startMinute}", "${it.endMinute}", "${it.column}", "${it.columns}")
        })
    }

    val trays = List(count / 3) {
        val today = LocalDate.parse("2026-12-30")
        val day = today.plusDays(d.pick(0, 0, 1, 1, -1, 2, 3, 7, 40, -20).toLong())
        fun near() = d.pick(today, today, day, day, today.plusDays(1), today.plusDays(3), today.plusDays(4), today.minusDays(5))
        val tasks = List(d.int(9)) { n ->
            TrayTask("t$n", d.pick("Call", "call", "Zed", "éclair", "B", "a"), if (d.chance(60)) near().toString() else null,
                if (d.chance(25)) near().toString() else null, if (d.chance(40)) d.pick("High", "Medium", "Low") else null, d.chance(20))
        }
        fun millis(s: String?) = s?.let { LocalDate.parse(it).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }
        val rail = tasks.map { RailTask(it.id, it.title, millis(it.due), millis(it.deadline), 0, it.priority, it.started) }
        val order = d.pick(*TaskOrder.entries.toTypedArray())
        val shelves = railShelves(rail, today, ZoneOffset.UTC, planning = day, order = order)
        TrayCase(today.toString(), day.toString(), order.name, tasks,
            shelves.entries.associate { (k, v) -> k.name to v.map { it.nodeId } },
            RailBucket.entries.filter { it != RailBucket.DAY }.map { chip(it, shelves, day, today) },
            RailBucket.entries.filter { it != RailBucket.DAY || day != today }.associate { it.name to emptyWord(it, day, today) })
    }
    return TimelineCases(drags, sits, days, trays)
}
