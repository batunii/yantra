package ie.shoonya.yantra.reminders

import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.DueReminderRow
import ie.shoonya.yantra.data.db.ReminderRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Keeps AlarmManager in sync with the database by observation, not hooks: the reminders Flow
 * (a property_value ⋈ node query) invalidates on any relevant write — set/change/clear,
 * complete, delete, widget or notification action, **and a sync pull**, which lands as a reindex
 * into the same tables — so every mutation path is covered without touching the repositories. The
 * in-memory [scheduled] map resets on process death; that's harmless because armed alarms live in
 * the OS, the first emission re-arms idempotently (equal PendingIntents replace), and
 * [ReminderReceiver] re-validates at delivery anyway.
 *
 * Runs on the app scope, which is `Dispatchers.Default` — never the main thread.
 *
 * Four sources, one plan: task reminders, event/sitting reminders, deadlines, and the morning
 * summary (from [NotifySettingsStore], and [replan]ned after it fires so the next one is armed).
 */
class ReminderManager(
    private val db: AppDatabase,
    private val scheduler: ReminderScheduler,
    private val settings: NotifySettingsStore,
    scope: CoroutineScope,
) {
    private var scheduled = mapOf<String, Alarm>()   // Alarm.key -> what is armed

    /** Bumped to make the plan re-read the clock — after the summary fires, or the date moves. */
    private val tick = MutableStateFlow(0L)

    init {
        scope.launch {
            // Due's def id is a per-install UUID; waiting on the Flow (not a one-shot
            // lookup) also covers the fresh-install case where seeding hasn't finished.
            val defId = db.propertyDao().observeBuiltInDefIdByName(BuiltIns.DUE_NAME)
                .filterNotNull().first()
            // One manager seeing every source is what keeps [sync]'s "cancel whatever left the
            // set" honest: a manager that could only see half the rows would cancel the other
            // half's alarms every time it ran.
            combine(
                db.propertyDao().observeActiveReminders(defId),
                db.eventDao().observeEventReminders(),
                db.propertyDao().observeDeadlines(BuiltIns.DEADLINE_DEF_ID),
                settings.state,
                tick,
            ) { tasks, events, deadlines, s, _ ->
                NotificationPlanner.alarms(expand(tasks) + events, deadlines, s, System.currentTimeMillis(), ZoneId.systemDefault())
            }
                .distinctUntilChanged()
                .collect { sync(it) }
        }
    }

    /** Plan again against the current clock. Cheap: only what changed is touched. */
    fun replan() {
        tick.value = tick.value + 1
    }

    @Synchronized
    private fun sync(alarms: List<Alarm>) {
        apply(Plan.fromAlarms(scheduled, alarms, System.currentTimeMillis()))
    }

    /**
     * Arms everything future as though nothing were armed, and forgets what it thought it knew.
     *
     * **Not the same call as [sync], and the difference is the whole point.** [sync] skips a row
     * whose instant it believes is already armed, which is what stops every keystroke re-arming
     * every alarm. That belief is exactly what is wrong after the system has cancelled the alarms
     * underneath us — revoking exact-alarm access does precisely that — so syncing then would
     * compare the rows against a map that still says "armed", change nothing, and leave the person
     * with no reminders at all and no way to tell.
     */
    @Synchronized
    private fun rearm(alarms: List<Alarm>) {
        scheduled = emptyMap()
        apply(Plan.fromAlarms(emptyMap(), alarms, System.currentTimeMillis()))
    }

    private fun apply(plan: Plan) {
        plan.cancel.forEach { scheduler.cancel(it) }
        plan.arm.forEach { scheduler.schedule(it) }
        // A thing that has left every alarm — finished, deleted, reminder cleared, here or on
        // another device by way of a sync — should not leave its notification sitting in the shade
        // asking about it either.
        val still = plan.armed.values.mapTo(HashSet()) { it.nodeId }
        plan.cancel.map { it.nodeId }.distinct().filter { it !in still }.forEach { scheduler.withdraw(it) }
        scheduled = plan.armed
    }

    /**
     * A due row's comma-separated offsets, as one alarm each.
     *
     * In Kotlin because the offsets are one column and SQLite has no readable way to turn a string
     * into rows. A row whose offsets do not parse yields nothing rather than an alarm at the due
     * instant itself, which would be a reminder nobody asked for at a moment they did not choose.
     */
    private fun expand(rows: List<DueReminderRow>): List<ReminderRow> =
        rows.flatMap { row ->
            ie.shoonya.yantra.data.format.Reminders.parse(row.reminders).map { offset ->
                ReminderRow(row.nodeId, offset, row.dueMillis - offset.toLong() * 60_000L)
            }
        }

    /**
     * One-shot for [BootReceiver] — after a reboot, an update, a clock change, or exact-alarm
     * access being taken away, none of which leave an alarm behind.
     */
    suspend fun rescheduleAll() {
        val defId = db.propertyDao().builtInDefIdByName(BuiltIns.DUE_NAME)
        val tasks = if (defId == null) emptyList() else db.propertyDao().activeRemindersOnce(defId)
        // Events do not depend on the property registry having been seeded, so they are rearmed even
        // when the Due def is somehow missing — a boot that lost the registry should not also lose
        // every meeting alarm.
        val rows = expand(tasks) + db.eventDao().eventRemindersOnce()
        val deadlines = db.propertyDao().deadlinesOnce(BuiltIns.DEADLINE_DEF_ID)
        rearm(
            NotificationPlanner.alarms(rows, deadlines, settings.current, System.currentTimeMillis(), ZoneId.systemDefault())
        )
    }

    /**
     * What to cancel and what to arm — the whole decision, with no AlarmManager in it.
     *
     * Separated so it can be tested. Everything this class does that could be wrong is in these
     * few lines, and reaching them through Room, a Flow and the alarm service meant none of it
     * had ever been tested at all.
     */
    internal data class Plan(
        val cancel: List<Alarm>,
        val arm: List<Alarm>,
        /** What is armed once this plan is applied — the caller's new memory. */
        val armed: Map<String, Alarm>,
    ) {
        companion object {
            /** The reminder-only form the tests were written against. */
            fun from(scheduled: Map<String, ReminderRow>, rows: List<ReminderRow>, now: Long): Plan =
                fromAlarms(scheduled.mapValues { Alarm.of(it.value) }, rows.map(Alarm::of), now)

            fun fromAlarms(scheduled: Map<String, Alarm>, rows: List<Alarm>, now: Long): Plan {
                // Keyed by kind, node *and* offset: two reminders on one task are two alarms, and a
                // deadline's day-before is not a reminder's day-before.
                val current = rows.associateBy { it.key }
                return Plan(
                    // Cancel only what left the row set (cleared/done/deleted). A row whose instant
                    // merely became "past" keeps its armed alarm — Doze and setWindow can deliver
                    // after the nominal time, and cancelling here would silently eat a reminder
                    // mid-flight. It is safe to leave armed because the receiver validates against
                    // the database before it shows anything.
                    cancel = (scheduled.keys - current.keys).mapNotNull { scheduled[it] },
                    // Only the future, and only where the instant is not the one already armed.
                    arm = current.values.filter {
                        it.atMillis > now && scheduled[it.key]?.atMillis != it.atMillis
                    },
                    armed = current,
                )
            }
        }
    }
}
