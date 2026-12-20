package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.ReminderRow
import ie.shoonya.yantra.reminders.Alarm
import ie.shoonya.yantra.reminders.AlarmKind
import ie.shoonya.yantra.reminders.DeadlineRow
import ie.shoonya.yantra.reminders.NotificationPlanner
import ie.shoonya.yantra.reminders.NotificationPlanner.DueItem
import ie.shoonya.yantra.reminders.NotificationPlanner.DueState
import ie.shoonya.yantra.reminders.NotificationPlanner.EventItem
import ie.shoonya.yantra.reminders.NotificationPlanner.EventState
import ie.shoonya.yantra.reminders.NotificationPlanner.NodeState
import ie.shoonya.yantra.reminders.NotifySettings
import ie.shoonya.yantra.reminders.ReminderManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** What fires when: from a set of items, the clock and the settings. */
class NotificationPlannerTest {

    private val dublin = ZoneId.of("Europe/Dublin")
    private val on = NotifySettings()
    private fun at(s: String, zone: ZoneId = dublin) =
        LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun midnight(d: String, zone: ZoneId = dublin) = LocalDate.parse(d).atStartOfDay(zone).toInstant().toEpochMilli()

    // ---- the morning summary ----

    @Test
    fun `the summary is today at eight when eight is still ahead`() {
        assertEquals(at("2026-03-10T08:00"), NotificationPlanner.nextSummaryAt(at("2026-03-10T07:59"), dublin, LocalTime.of(8, 0)))
    }

    @Test
    fun `the summary is tomorrow once eight has passed, and at eight exactly`() {
        assertEquals(at("2026-03-11T08:00"), NotificationPlanner.nextSummaryAt(at("2026-03-10T08:00"), dublin, LocalTime.of(8, 0)))
        assertEquals(at("2026-03-11T08:00"), NotificationPlanner.nextSummaryAt(at("2026-03-10T21:00"), dublin, LocalTime.of(8, 0)))
    }

    /** 29 March 2026: Dublin goes from 01:00 straight to 02:00. A summary set for 01:30 still comes. */
    @Test
    fun `a summary time inside the spring-forward gap lands just after it`() {
        val got = NotificationPlanner.nextSummaryAt(at("2026-03-28T22:00"), dublin, LocalTime.of(1, 30))
        assertEquals(at("2026-03-29T02:30"), got)
    }

    /** Eight o'clock is eight o'clock on the clock either side of a change, not 24 hours later. */
    @Test
    fun `the next summary across a DST change is at the same wall-clock time`() {
        val got = NotificationPlanner.nextSummaryAt(at("2026-03-28T09:00"), dublin, LocalTime.of(8, 0))
        assertEquals(LocalDateTime.parse("2026-03-29T08:00"), java.time.Instant.ofEpochMilli(got).atZone(dublin).toLocalDateTime())
        assertEquals(23L * 3600_000L, got - at("2026-03-28T08:00"))
    }

    @Test
    fun `a summary is planned in the zone the phone is in`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val now = at("2026-06-01T12:00")   // 20:00 in Tokyo
        assertEquals(at("2026-06-02T08:00", tokyo), NotificationPlanner.nextSummaryAt(now, tokyo, LocalTime.of(8, 0)))
    }

    @Test
    fun `switching the summary off removes its alarm`() {
        val now = at("2026-03-10T07:00")
        assertTrue(NotificationPlanner.alarms(emptyList(), emptyList(), on, now, dublin).any { it.kind == AlarmKind.SUMMARY })
        assertTrue(NotificationPlanner.alarms(emptyList(), emptyList(), on.copy(summary = false), now, dublin).none { it.kind == AlarmKind.SUMMARY })
    }

    // ---- the summary's words ----

    private val day = LocalDate.parse("2026-03-10")

    @Test
    fun `nothing planned means no summary`() {
        assertNull(NotificationPlanner.summary(day, dublin, emptyList(), emptyList()))
    }

    @Test
    fun `timed things come first in order, then the ones that are just today`() {
        val s = NotificationPlanner.summary(
            day, dublin,
            due = listOf(
                DueItem("a", "Write report", false, midnight("2026-03-10"), hasTime = false),
                DueItem("b", "Call bank", false, at("2026-03-10T15:00"), hasTime = true),
                DueItem("c", "Done already", true, at("2026-03-10T09:00"), hasTime = true),
                DueItem("d", "Tomorrow's", false, midnight("2026-03-11"), hasTime = false),
            ),
            events = listOf(
                EventItem("e", "Standup", at("2026-03-10T09:30"), allDay = false, cancelled = false),
                EventItem("f", "Cancelled", at("2026-03-10T10:00"), allDay = false, cancelled = true),
            ),
        )!!
        assertEquals(listOf("Standup", "Call bank", "Write report"), s.items.map { it.title })
        assertEquals(LocalTime.of(9, 30), s.items[0].time)
        assertNull(s.items[2].time)
        assertEquals(3, s.count)
    }

    /** A task due today and sat for this morning is one thing, at the sitting's time. */
    @Test
    fun `a task due today with a sitting today is counted once, at its earliest time`() {
        val s = NotificationPlanner.summary(
            day, dublin,
            due = listOf(DueItem("t", "Essay", false, midnight("2026-03-10"), hasTime = false)),
            events = listOf(
                EventItem("s1", "Essay", at("2026-03-10T10:00"), false, false, forTaskId = "t"),
                EventItem("s2", "Essay", at("2026-03-10T14:00"), false, false, forTaskId = "t"),
            ),
        )!!
        assertEquals(1, s.count)
        assertEquals(LocalTime.of(10, 0), s.items.single().time)
    }

    @Test
    fun `a sitting for a finished task is not planned`() {
        assertNull(
            NotificationPlanner.summary(
                day, dublin, emptyList(),
                listOf(EventItem("s", "Essay", at("2026-03-10T10:00"), false, false, forTaskId = "t", forDone = true)),
            )
        )
    }

    @Test
    fun `only the first three are named`() {
        val due = (1..5).map { DueItem("n$it", "T$it", false, at("2026-03-10T0$it:00"), true) }
        val s = NotificationPlanner.summary(day, dublin, due, emptyList())!!
        assertEquals(5, s.count)
        assertEquals(listOf("T1", "T2", "T3"), s.first.map { it.title })
    }

    // ---- deadlines ----

    @Test
    fun `a deadline warns the day before and the morning of, at the summary time`() {
        val alarms = NotificationPlanner.alarms(
            emptyList(), listOf(DeadlineRow("t", midnight("2026-03-12"))), on, at("2026-03-10T12:00"), dublin,
        ).filter { it.kind == AlarmKind.DEADLINE }
        assertEquals(
            mapOf(1440 to at("2026-03-11T08:00"), 0 to at("2026-03-12T08:00")),
            alarms.associate { it.offsetMin to it.atMillis },
        )
    }

    @Test
    fun `deadlines can be switched off`() {
        val alarms = NotificationPlanner.alarms(
            emptyList(), listOf(DeadlineRow("t", midnight("2026-03-12"))), on.copy(deadlines = false), at("2026-03-10T12:00"), dublin,
        )
        assertTrue(alarms.none { it.kind == AlarmKind.DEADLINE })
    }

    /** Indexed as Dublin midnight, read in New York: still the 12th, not the evening of the 11th. */
    @Test
    fun `a deadline stays on its day after flying west`() {
        val ny = ZoneId.of("America/New_York")
        assertEquals(LocalDate.parse("2026-03-12"), NotificationPlanner.deadlineDay(midnight("2026-03-12"), ny))
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals(LocalDate.parse("2026-03-12"), NotificationPlanner.deadlineDay(midnight("2026-03-12"), tokyo))
    }

    @Test
    fun `a deadline alarm is stale once the task is done or the deadline moves`() {
        val due = midnight("2026-03-12")
        val expected = at("2026-03-12T08:00")
        val open = NodeState(done = false, deleted = false)
        assertTrue(NotificationPlanner.deadlineWanted(on, 0, expected, open, due, dublin))
        assertFalse(NotificationPlanner.deadlineWanted(on, 0, expected, open.copy(done = true), due, dublin))
        assertFalse(NotificationPlanner.deadlineWanted(on, 0, expected, open, midnight("2026-03-13"), dublin))
        assertFalse(NotificationPlanner.deadlineWanted(on, 0, expected, open, null, dublin))
        assertFalse(NotificationPlanner.deadlineWanted(on.copy(deadlines = false), 0, expected, open, due, dublin))
    }

    // ---- starting now ----

    @Test
    fun `reminders are planned only while Starting now is on`() {
        val rows = listOf(ReminderRow("t", 0, at("2026-03-10T15:00")))
        val now = at("2026-03-10T12:00")
        assertEquals(1, NotificationPlanner.alarms(rows, emptyList(), on, now, dublin).count { it.kind == AlarmKind.REMIND })
        assertEquals(0, NotificationPlanner.alarms(rows, emptyList(), on.copy(startingNow = false), now, dublin).count { it.kind == AlarmKind.REMIND })
    }

    /** Turning it off cancels every reminder that was armed — the plan sees them leave the set. */
    @Test
    fun `turning Starting now off cancels what was armed`() {
        val now = at("2026-03-10T12:00")
        val rows = listOf(ReminderRow("t", 0, at("2026-03-10T15:00")))
        val before = NotificationPlanner.alarms(rows, emptyList(), on, now, dublin)
        val after = NotificationPlanner.alarms(rows, emptyList(), on.copy(startingNow = false), now, dublin)
        val p = ReminderManager.Plan.fromAlarms(before.associateBy { it.key }, after, now)
        assertEquals(listOf("t"), p.cancel.map { it.nodeId })
    }

    /** A deadline's day-before and a reminder's day-before on the same task are two alarms. */
    @Test
    fun `kinds never share a key`() {
        val r = Alarm(AlarmKind.REMIND, "t", 1440, 1L)
        val d = Alarm(AlarmKind.DEADLINE, "t", 1440, 1L)
        assertTrue(r.key != d.key)
        assertEquals(ReminderRow("t", 1440, 1L).key, r.key)
    }

    @Test
    fun `planning the same items twice gives the same alarms`() {
        val now = at("2026-03-10T12:00")
        val rows = listOf(ReminderRow("a", 0, at("2026-03-10T15:00")), ReminderRow("b", 30, at("2026-03-10T16:00")))
        val dl = listOf(DeadlineRow("c", midnight("2026-03-12")))
        val first = NotificationPlanner.alarms(rows, dl, on, now, dublin)
        assertEquals(first, NotificationPlanner.alarms(rows.reversed(), dl, on, now + 1000, dublin))
        val p = ReminderManager.Plan.fromAlarms(first.associateBy { it.key }, first, now)
        assertTrue("re-armed on an identical plan: ${p.arm}", p.arm.isEmpty())
        assertTrue(p.cancel.isEmpty())
    }

    // ---- at delivery ----

    private val open = NodeState(done = false, deleted = false)

    @Test
    fun `a task reminder fires only while it still matches`() {
        val due = DueState(atMillis = 10_000_000L, offsets = listOf(30, 0))
        val expected = 10_000_000L - 30 * 60_000L
        assertTrue(NotificationPlanner.reminderWanted(on, 30, expected, open, null, due))
        assertFalse("done", NotificationPlanner.reminderWanted(on, 30, expected, open.copy(done = true), null, due))
        assertFalse("deleted", NotificationPlanner.reminderWanted(on, 30, expected, open.copy(deleted = true), null, due))
        assertFalse("gone", NotificationPlanner.reminderWanted(on, 30, expected, null, null, due))
        assertFalse("offset removed", NotificationPlanner.reminderWanted(on, 30, expected, open, null, due.copy(offsets = listOf(0))))
        assertFalse("due moved", NotificationPlanner.reminderWanted(on, 30, expected, open, null, due.copy(atMillis = 20_000_000L)))
        assertFalse("switched off", NotificationPlanner.reminderWanted(on.copy(startingNow = false), 30, expected, open, null, due))
    }

    @Test
    fun `a sitting is silent once its task is finished or gone`() {
        val sitting = EventState(cancelled = false, reminderMin = 0, startUtc = 5_000_000L, forTask = open, isSitting = true)
        assertTrue(NotificationPlanner.reminderWanted(on, 0, 5_000_000L, open, sitting, null))
        assertFalse(NotificationPlanner.reminderWanted(on, 0, 5_000_000L, open, sitting.copy(forTask = open.copy(done = true)), null))
        assertFalse(NotificationPlanner.reminderWanted(on, 0, 5_000_000L, open, sitting.copy(forTask = null), null))
    }

    @Test
    fun `an event is silent once cancelled, cleared or moved`() {
        val event = EventState(cancelled = false, reminderMin = 5, startUtc = 5_000_000L, forTask = null, isSitting = false)
        val expected = 5_000_000L - 5 * 60_000L
        assertTrue(NotificationPlanner.reminderWanted(on, 5, expected, open, event, null))
        assertFalse(NotificationPlanner.reminderWanted(on, 5, expected, open, event.copy(cancelled = true), null))
        assertFalse(NotificationPlanner.reminderWanted(on, 5, expected, open, event.copy(reminderMin = null), null))
        assertFalse(NotificationPlanner.reminderWanted(on, 5, expected, open, event.copy(startUtc = 6_000_000L), null))
    }

    /**
     * A snooze carries the instant it was originally for, so the same check decides it: snoozed,
     * then finished in the app, it stays quiet; snoozed and left alone, it comes back.
     */
    @Test
    fun `a snoozed reminder comes back ten minutes later unless the task was finished meanwhile`() {
        val now = 1_000_000L
        assertEquals(now + 10 * 60_000L, NotificationPlanner.snoozeUntil(now))
        val due = DueState(atMillis = now, offsets = listOf(0))
        assertTrue(NotificationPlanner.reminderWanted(on, 0, now, open, null, due))
        assertFalse(NotificationPlanner.reminderWanted(on, 0, now, open.copy(done = true), null, due))
    }
}
