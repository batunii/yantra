package oracle

// What Android would tell you, and when: random pages through `PageMapper`, the planner over the rows
// its queries would read (`db/Daos.kt`: observeActiveReminders, observeEventReminders,
// observeDeadlines, dueInRangeOnce, startingInRangeOnce), and the words cut out of `ReminderReceiver`.

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.EventEntity
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.PropertyValueEntity
import ie.shoonya.yantra.data.db.ReminderRow
import ie.shoonya.yantra.data.format.*
import ie.shoonya.yantra.data.workspace.PageMapper
import ie.shoonya.yantra.reminders.*
import ie.shoonya.yantra.ui.format.Clock
import kotlinx.serialization.Serializable
import oracle.notify.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

@Serializable
data class NotifyNotice(
    val key: String, val at: Long, val title: String, val body: String, val actions: String,
    val tag: String, val opens: String?, val focus: String?, val lines: List<String>,
)

@Serializable
data class NotifyCase(
    val zone: String, val now: Long, val summary: Boolean, val summaryAt: Int, val startingNow: Boolean, val deadlines: Boolean, val is24: Boolean,
    /** The pages, as files. */
    val pages: List<String>,
    /** Every alarm the planner keeps, `key at`, past ones included. */
    val alarms: List<String>,
    /** The ones still ahead that would be shown if they fired now. */
    val notices: List<NotifyNotice>,
)

fun notifyCases(count: Int): List<NotifyCase> {
    val titles = listOf("Call the bank", "Send [[Asha]] the draft", "**Water** the plants", "", "Stand-up", "Pay rent", "Gym")
    Locale.setDefault(Locale.US)
    return (0 until count).map { n ->
        val d = Dice(41_000L + n)
        val zone = ZoneId.of(d.pick("Europe/Dublin", "Asia/Kolkata", "America/New_York", "Europe/Dublin"))
        // Around a change of the clocks some of the time.
        val today = d.pick(LocalDate.of(2026, 12, 24), LocalDate.of(2027, 3, 28), LocalDate.of(2026, 10, 25), LocalDate.of(2027, 3, 14))
            .plusDays(d.pick(-1, 0, 0, 1).toLong())
        val now = today.atTime(d.int(24), d.int(60), d.int(60)).atZone(zone).toInstant().toEpochMilli()
        fun day() = today.plusDays(d.pick(-2, -1, 0, 0, 0, 1, 1, 2, 3, 6, 9).toLong())
        fun clock() = LocalTime.of(d.pick(0, 1, 2, 7, 8, 9, 12, 17, 23, d.int(24)), d.pick(0, 15, 30, d.int(60)))
        var ids = 0
        val tasks = mutableListOf<String>()
        fun task(): TaskRef {
            val id = "t${ids++}"
            tasks += id
            val due = if (d.chance(70)) {
                val value = if (d.chance(35)) DueValue.AllDay(day()) else DueValue.At(day().atTime(clock()).atZone(zone).toInstant())
                val reminders = if (d.chance(60)) (0 until 1 + d.int(3)).map { d.pick(0, 0, 10, 30, 60, 120, 1440, 2880, -15, 45) } else emptyList()
                DueSpec(value, DueSpec.reminders(reminders))
            } else null
            return TaskRef(id, d.of(titles), if (d.chance(20)) TaskStatus.DONE else TaskStatus.OPEN,
                due = due, deadline = if (d.chance(30)) day() else null)
        }
        fun event(): EventRef {
            val allDay = d.chance(20)
            val start = if (allDay) day().atStartOfDay() else day().atTime(clock())
            val end = if (allDay) start.plusDays(1) else start.plusMinutes(d.pick(0, 30, 60).toLong())
            val zoned = if (!allDay && d.chance(25)) ZoneId.of(d.pick("Asia/Tokyo", "America/New_York", "Europe/Dublin")) else null
            val sitting = tasks.isNotEmpty() && d.chance(35)
            val cancelled = d.chance(10)
            return EventRef(
                id = "e${ids++}", title = if (sitting) d.pick("", "", "Deep work") else d.of(titles),
                time = EventTime(start, end, zoned, allDay),
                forTaskId = if (sitting) (if (d.chance(8)) "gone" else d.of(tasks)) else null,
                series = if (cancelled) SeriesRef("s1") else null, cancelled = cancelled,
                reminderMin = if (d.chance(65)) d.pick(0, 0, 5, 10, 30, 60, 90, 1440, -30) else null,
            )
        }
        val docs = (0 until 1 + d.int(2)).map { p ->
            val blocks = (0 until 1 + d.int(12)).map { if (d.chance(60)) task() else event() }
            PageDoc(id = "p$p", type = NodeType.LIST, parent = null, title = "List $p", modifiedAt = Instant.parse("2026-12-01T10:00:00Z"), device = "d", blocks = blocks)
        }

        val mapped = docs.map { PageMapper.toRows(it, "", zone) }
        val nodes: Map<String, NodeEntity> = mapped.flatMap { listOf(it.page) + it.children }.associateBy { it.id }
        val values: List<PropertyValueEntity> = mapped.flatMap { it.values }
        val events: Map<String, EventEntity> = mapped.flatMap { it.events }.associateBy { it.nodeId }
        val dues = values.filter { it.defId == BuiltIns.DUE_DEF_ID && it.vDate != null }
        fun open(id: String) = nodes.getValue(id).done.not()

        val reminders = dues.filter { it.vReminders != null && open(it.nodeId) }.flatMap { v ->
            Reminders.parse(v.vReminders).map { ReminderRow(v.nodeId, it, v.vDate!! - it.toLong() * 60_000L) }
        } + events.values.filter { it.reminderMin != null && !it.cancelled }
            .map { ReminderRow(it.nodeId, it.reminderMin!!, it.startUtc - it.reminderMin!! * 60_000L) }
        val deadlines = values.filter { it.defId == BuiltIns.DEADLINE_DEF_ID && it.vDate != null && open(it.nodeId) }
            .map { DeadlineRow(it.nodeId, it.vDate!!) }

        val summaryAt = d.pick(480, 480, 0, 90, 1439, d.int(1440))
        val settings = NotifySettings(
            summary = d.chance(80), summaryAt = LocalTime.of(summaryAt / 60, summaryAt % 60),
            startingNow = d.chance(88), deadlines = d.chance(85),
        )
        val is24 = d.chance(60)
        Clock.phone24 = is24
        val alarms = NotificationPlanner.alarms(reminders, deadlines, settings, now, zone)

        fun state(id: String) = nodes[id]?.let { NotificationPlanner.NodeState(it.done, it.deletedAt != null) }
        val notices = mutableListOf<NotifyNotice>()
        alarms.filter { it.atMillis > now }.forEach { a ->
            val node = nodes[a.nodeId]
            when (a.kind) {
                AlarmKind.REMIND -> {
                    val e = events[a.nodeId]
                    val forTask = e?.forNodeId?.let { nodes[it] }
                    val due = if (e != null) null else dues.firstOrNull { it.nodeId == a.nodeId }
                        .let { NotificationPlanner.DueState(it?.vDate, Reminders.parse(it?.vReminders)) }
                    val wanted = NotificationPlanner.reminderWanted(
                        settings, a.offsetMin, a.atMillis, state(a.nodeId),
                        e?.let {
                            NotificationPlanner.EventState(it.cancelled, it.reminderMin, it.startUtc,
                                forTask?.let { t -> NotificationPlanner.NodeState(t.done, t.deletedAt != null) }, it.forNodeId != null)
                        },
                        due,
                    )
                    if (wanted && node != null) {
                        val w = reminderWords(node, e, forTask, a.offsetMin, a.nodeId)
                        notices += NotifyNotice(a.key, a.atMillis, w[0]!!, w[1]!!, w[5]!!, w[2]!!, w[3], w[4], emptyList())
                    }
                }
                AlarmKind.DEADLINE -> {
                    val deadline = values.firstOrNull { it.nodeId == a.nodeId && it.defId == BuiltIns.DEADLINE_DEF_ID }?.vDate
                    if (NotificationPlanner.deadlineWanted(settings, a.offsetMin, a.atMillis, state(a.nodeId), deadline, zone) && node != null) {
                        notices += NotifyNotice(a.key, a.atMillis, deadlineTitle(node), deadlineText(a.offsetMin), "Start focus,Done",
                            a.nodeId, a.nodeId, a.nodeId, emptyList())
                    }
                }
                AlarmKind.SUMMARY -> {}
            }
        }
        // The morning note, for the next seven mornings, each with what is planned that day as things stand.
        if (settings.summary) {
            val first = Instant.ofEpochMilli(NotificationPlanner.nextSummaryAt(now, zone, settings.summaryAt)).atZone(zone).toLocalDate()
            for (i in 0 until 7) {
                val on = first.plusDays(i.toLong())
                val at = NotificationPlanner.instantOf(on, settings.summaryAt, zone)
                // The day is the one the alarm fires on, as `fireSummary` reads it.
                val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
                val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                // The queries order by the instant; rows that tie come in no promised order, so here by id.
                val due = dues.filter { it.vDate!! >= from && it.vDate!! < to }.sortedWith(compareBy({ it.vDate }, { it.nodeId })).map {
                    val t = nodes.getValue(it.nodeId)
                    NotificationPlanner.DueItem(it.nodeId, Links.plain(t.title.orEmpty()), t.done, it.vDate!!, it.vBool == true)
                }
                val planned = events.values.filter { it.startUtc >= from && it.startUtc < to }.sortedWith(compareBy({ it.startUtc }, { it.nodeId })).map {
                    val own = nodes.getValue(it.nodeId).title
                    val task = it.forNodeId?.let { id -> nodes[id] }
                    NotificationPlanner.EventItem(it.nodeId, Links.plain((if (it.forNodeId != null) task?.title ?: own else own).orEmpty()),
                        it.startUtc, it.allDay, it.cancelled, it.forNodeId, task?.done ?: false)
                }
                val summary = NotificationPlanner.summary(day, zone, due, planned) ?: continue
                val words = summaryWords(summary, is24)
                notices += NotifyNotice("summary:today@0", at, "Planned for today", words[0], "", "yantra:summary", null, null, words.drop(1))
            }
        }
        NotifyCase(
            zone.id, now, settings.summary, summaryAt, settings.startingNow, settings.deadlines, is24,
            docs.map { PageCodec.encode(it) }, alarms.map { "${it.key} ${it.atMillis}" },
            notices.sortedWith(compareBy({ it.at }, { it.key })),
        )
    }
}
