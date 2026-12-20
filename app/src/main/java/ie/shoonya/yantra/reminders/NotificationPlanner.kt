package ie.shoonya.yantra.reminders

import ie.shoonya.yantra.data.db.ReminderRow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The three kinds of alarm the app arms, and the part of each one's identity that is not the node.
 *
 * [scheme] is the host of the PendingIntent's data URI, which is what makes two alarms two alarms
 * to AlarmManager (`Intent.filterEquals` ignores extras). [REMIND] keeps the URI it always had, so
 * an alarm armed by an older build is still the same alarm and can still be cancelled.
 */
enum class AlarmKind(val scheme: String) {
    /** A task's own reminder, a sitting's or an event's: "it is time" or "in 30 minutes". */
    REMIND("reminder"),

    /** The day before a deadline, or the morning of it. */
    DEADLINE("deadline"),

    /** "Planned for today" — one a day, no node. */
    SUMMARY("summary"),
}

/** One alarm, whatever its kind. [offsetMin] is a reminder's lead time or a deadline's day-before. */
data class Alarm(
    val kind: AlarmKind,
    val nodeId: String,
    val offsetMin: Int,
    val atMillis: Long,
) {
    /** Stable identity. A reminder's matches [ReminderRow.key], so the two can never disagree. */
    val key: String get() = if (kind == AlarmKind.REMIND) "$nodeId@$offsetMin" else "${kind.scheme}:$nodeId@$offsetMin"

    companion object {
        fun of(row: ReminderRow) = Alarm(AlarmKind.REMIND, row.nodeId, row.offsetMin, row.atMillis)
    }
}

/** What the person asked to be told about, from Settings. Device-local, never synced. */
data class NotifySettings(
    val summary: Boolean = true,
    val summaryAt: LocalTime = LocalTime.of(8, 0),
    val startingNow: Boolean = true,
    val deadlines: Boolean = true,
)

/** An open task's deadline, as the index holds it: local midnight of the day, when it was indexed. */
data class DeadlineRow(val nodeId: String, val deadlineMillis: Long)

/**
 * Everything about *what fires when*, with no Android in it.
 *
 * The manager feeds it rows and the clock; the receiver asks it whether an alarm that has just
 * fired is still wanted. Both halves are here so the tests can hold the whole decision.
 */
object NotificationPlanner {

    const val SNOOZE_MIN = 10

    /** A deadline alarm's offset: the day before, or the morning of. */
    const val DEADLINE_DAY_BEFORE = 1440
    const val DEADLINE_MORNING_OF = 0

    /** The summary has no node; this stands in for one in its key and its data URI. */
    const val SUMMARY_NODE = "today"

    /**
     * Every alarm that should exist, past ones included.
     *
     * Past instants stay in the set on purpose — see [ReminderManager.Plan]: dropping them would
     * read as "left the set" and cancel an alarm Doze may still be about to deliver.
     */
    fun alarms(
        reminders: List<ReminderRow>,
        deadlines: List<DeadlineRow>,
        settings: NotifySettings,
        now: Long,
        zone: ZoneId,
    ): List<Alarm> = buildList {
        if (settings.startingNow) reminders.forEach { add(Alarm.of(it)) }
        if (settings.deadlines) deadlines.forEach { d ->
            for (offset in listOf(DEADLINE_DAY_BEFORE, DEADLINE_MORNING_OF)) {
                add(Alarm(AlarmKind.DEADLINE, d.nodeId, offset, deadlineAlarmAt(d.deadlineMillis, offset, settings.summaryAt, zone)))
            }
        }
        if (settings.summary) {
            add(Alarm(AlarmKind.SUMMARY, SUMMARY_NODE, 0, nextSummaryAt(now, zone, settings.summaryAt)))
        }
    }.sortedBy { it.key }

    /**
     * The next time the summary is due: today at [at] if that is still ahead, otherwise tomorrow.
     *
     * Through [ZonedDateTime.of], so a time that does not exist on a spring-forward morning resolves
     * to the moment after the gap and an autumn time that happens twice resolves to the first.
     */
    fun nextSummaryAt(now: Long, zone: ZoneId, at: LocalTime): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val todayAt = instantOf(today, at, zone)
        return if (todayAt > now) todayAt else instantOf(today.plusDays(1), at, zone)
    }

    fun instantOf(day: LocalDate, time: LocalTime, zone: ZoneId): Long =
        ZonedDateTime.of(day, time, zone).toInstant().toEpochMilli()

    /**
     * The calendar day a deadline is on, read in [zone].
     *
     * The index stores it as midnight *where the phone was when it indexed*. Read naively in a zone
     * to the west, that midnight is the previous evening — a deadline on the 5th would warn about
     * the 4th. A stored midnight is never more than 14 hours off a real one, so anything past noon
     * belongs to the next day.
     */
    fun deadlineDay(deadlineMillis: Long, zone: ZoneId): LocalDate {
        val z = Instant.ofEpochMilli(deadlineMillis).atZone(zone)
        return if (z.hour >= 12) z.toLocalDate().plusDays(1) else z.toLocalDate()
    }

    fun deadlineAlarmAt(deadlineMillis: Long, offsetMin: Int, at: LocalTime, zone: ZoneId): Long {
        val day = deadlineDay(deadlineMillis, zone)
        val on = if (offsetMin == DEADLINE_DAY_BEFORE) day.minusDays(1) else day
        return instantOf(on, at, zone)
    }

    fun snoozeUntil(now: Long): Long = now + SNOOZE_MIN * 60_000L

    // ---- at delivery ----

    /** What the receiver found in the database for the node an alarm is about. */
    data class NodeState(val done: Boolean, val deleted: Boolean)

    data class EventState(
        val cancelled: Boolean,
        val reminderMin: Int?,
        val startUtc: Long,
        /** The task a sitting is for; null for an ordinary event. */
        val forTask: NodeState?,
        val isSitting: Boolean,
    )

    data class DueState(val atMillis: Long?, val offsets: List<Int>)

    /**
     * Whether a reminder that has just fired should still be shown.
     *
     * The alarm is a promise made earlier; the database is what is true now. A task finished, a
     * sitting whose task was finished or thrown away, an event cancelled, a reminder cleared or a
     * due moved since arming — each of those makes the alarm stale, and a stale alarm says nothing.
     * A snooze carries the original instant, so the same check covers it.
     */
    fun reminderWanted(
        settings: NotifySettings,
        offsetMin: Int,
        expectedAt: Long,
        node: NodeState?,
        event: EventState?,
        due: DueState?,
    ): Boolean {
        if (!settings.startingNow) return false
        if (node == null || node.done || node.deleted) return false
        if (event != null) {
            if (event.isSitting && (event.forTask == null || event.forTask.done || event.forTask.deleted)) return false
            if (event.cancelled) return false
            val offset = event.reminderMin ?: return false
            return event.startUtc - offset * 60_000L == expectedAt
        }
        if (due == null || offsetMin !in due.offsets) return false
        val at = due.atMillis ?: return false
        return at - offsetMin * 60_000L == expectedAt
    }

    fun deadlineWanted(
        settings: NotifySettings,
        offsetMin: Int,
        expectedAt: Long,
        node: NodeState?,
        deadlineMillis: Long?,
        zone: ZoneId,
    ): Boolean {
        if (!settings.deadlines) return false
        if (node == null || node.done || node.deleted || deadlineMillis == null) return false
        return deadlineAlarmAt(deadlineMillis, offsetMin, settings.summaryAt, zone) == expectedAt
    }

    // ---- the summary's words ----

    data class DueItem(
        val nodeId: String,
        val title: String,
        val done: Boolean,
        val dueMillis: Long,
        val hasTime: Boolean,
    )

    data class EventItem(
        val nodeId: String,
        val title: String,
        val startUtc: Long,
        val allDay: Boolean,
        val cancelled: Boolean,
        /** Set for a sitting: the task it is time for. */
        val forTaskId: String? = null,
        val forDone: Boolean = false,
    )

    /** One line of the summary. [time] is null for something that is simply on today. */
    data class Planned(val title: String, val time: LocalTime?)

    data class DaySummary(val items: List<Planned>) {
        val count: Int get() = items.size
        val first: List<Planned> get() = items.take(3)
    }

    /**
     * What is planned for [day]: tasks due that day (with a time or without), tasks given a sitting
     * that day, and the app's own events. A task due today *and* sat for today is one thing, at its
     * earliest time. Timed things first, in order; then the ones that are just "today".
     *
     * Null when there is nothing, so the summary is skipped rather than saying "0 planned".
     */
    fun summary(day: LocalDate, zone: ZoneId, due: List<DueItem>, events: List<EventItem>): DaySummary? {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        fun inDay(t: Long) = t in from until to
        fun timeOf(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalTime()

        // key → (title, earliest time or null)
        val byKey = LinkedHashMap<String, Planned>()
        fun put(key: String, p: Planned) {
            val had = byKey[key]
            byKey[key] = when {
                had == null -> p
                had.time == null -> if (p.time != null) p else had
                p.time != null && p.time < had.time -> p
                else -> had
            }
        }
        due.filter { !it.done && inDay(it.dueMillis) && it.title.isNotBlank() }.forEach {
            put(it.nodeId, Planned(it.title, if (it.hasTime) timeOf(it.dueMillis) else null))
        }
        events.filter { !it.cancelled && inDay(it.startUtc) && it.title.isNotBlank() }.forEach {
            if (it.forTaskId != null) {
                if (!it.forDone) put(it.forTaskId, Planned(it.title, timeOf(it.startUtc)))
            } else {
                put(it.nodeId, Planned(it.title, if (it.allDay) null else timeOf(it.startUtc)))
            }
        }
        if (byKey.isEmpty()) return null
        val items = byKey.values.sortedWith(compareBy<Planned>({ it.time == null }, { it.time }))
        return DaySummary(items)
    }
}
