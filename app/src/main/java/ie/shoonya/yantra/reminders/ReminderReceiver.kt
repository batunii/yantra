package ie.shoonya.yantra.reminders

import ie.shoonya.yantra.ui.format.Clock
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ie.shoonya.yantra.App
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.MainActivity
import ie.shoonya.yantra.R
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.ui.theme.loadThemeController
import ie.shoonya.yantra.widget.ListWidgetProvider
import ie.shoonya.yantra.widget.WidgetRefresh
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Fires every notification the planner arms — a reminder ("Starting now"), a deadline, the morning
 * summary — and handles their "Done" and "Snooze 10 min" actions.
 *
 * Every alarm is validated against the database at delivery: the alarm is a promise made earlier,
 * the database is what is true now (see [NotificationPlanner.reminderWanted]).
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Clock.phone24 = android.text.format.DateFormat.is24HourFormat(context)
        val nodeId = intent.getStringExtra(Reminders.EXTRA_NODE_ID) ?: return
        val container = (context.applicationContext as App).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                val offsetMin = intent.getIntExtra(Reminders.EXTRA_OFFSET, 0)
                val at = intent.getLongExtra(Reminders.EXTRA_AT, 0L)
                when (intent.action) {
                    Reminders.ACTION_FIRE -> {
                        // Older builds armed reminders without a kind; every one of them was a reminder.
                        val kind = intent.getStringExtra(Reminders.EXTRA_KIND)
                            ?.let { runCatching { AlarmKind.valueOf(it) }.getOrNull() } ?: AlarmKind.REMIND
                        when (kind) {
                            AlarmKind.REMIND -> fire(context, container, nodeId, offsetMin, at)
                            AlarmKind.DEADLINE -> fireDeadline(context, container, nodeId, offsetMin, at)
                            AlarmKind.SUMMARY -> {
                                fireSummary(context, container)
                                // The next morning's, now that this one is in the past.
                                container.reminders.replan()
                            }
                        }
                    }
                    Reminders.ACTION_MARK_DONE -> {
                        container.nodes.setDone(nodeId, true)
                        // Every notification this task has posted, not just the one that was tapped.
                        container.reminderScheduler.withdraw(nodeId)
                        WidgetRefresh.refreshListWidgets(context)
                    }
                    Reminders.ACTION_SNOOZE -> {
                        NotificationManagerCompat.from(context).cancel(
                            intent.getStringExtra(Reminders.EXTRA_DISMISS_TAG) ?: nodeId, offsetMin,
                        )
                        container.reminderScheduler.snooze(
                            nodeId, offsetMin, originalAt = at,
                            until = NotificationPlanner.snoozeUntil(System.currentTimeMillis()),
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    // ---- Starting now ----

    private suspend fun fire(
        context: Context,
        container: AppContainer,
        nodeId: String,
        offsetMin: Int,
        expectedAt: Long,
    ) {
        val node = container.nodes.byId(nodeId)
        val event = container.db.eventDao().byId(nodeId)
        // A sitting is a reminder about a *task* — CALENDAR_PLAN.md §13. It has no words of its own,
        // it deep-links to the thing it is time for, and it says nothing if that thing has since
        // been finished or thrown away: an alarm for work already done is the worst kind.
        val forTask = event?.forNodeId?.let { container.nodes.byId(it) }
        val due = if (event != null) null else {
            val dueDefId = container.db.propertyDao().builtInDefIdByName(BuiltIns.DUE_NAME)
            val row = dueDefId?.let { id ->
                container.db.propertyDao().valuesForNodeOnce(nodeId).firstOrNull { it.defId == id }
            }
            NotificationPlanner.DueState(row?.vDate, ie.shoonya.yantra.data.format.Reminders.parse(row?.vReminders))
        }
        val wanted = NotificationPlanner.reminderWanted(
            settings = container.notifySettings.current,
            offsetMin = offsetMin,
            expectedAt = expectedAt,
            node = node?.let { NotificationPlanner.NodeState(it.done, it.deletedAt != null) },
            event = event?.let { e ->
                NotificationPlanner.EventState(
                    cancelled = e.cancelled,
                    reminderMin = e.reminderMin,
                    startUtc = e.startUtc,
                    forTask = forTask?.let { NotificationPlanner.NodeState(it.done, it.deletedAt != null) },
                    isSitting = e.forNodeId != null,
                )
            },
            due = due,
        )
        if (!wanted || node == null) return

        val isEvent = event != null
        // What there is to focus on: the task a sitting is for, or a task with a time of its own.
        // An appointment has nothing to time.
        val focusTask = forTask?.id ?: if (!isEvent) nodeId else null
        // A sitting opens the task rather than itself — a bare hour with nothing in it is not
        // somewhere to be sent.
        val opens = forTask?.id ?: nodeId
        // Tagged by node, numbered by offset. Two reminders on one task are two notifications, and
        // the tag is what lets "Done" clear every one of them. A sitting is tagged by its task, so
        // finishing the task clears it too.
        val tag = forTask?.id ?: nodeId

        val title = Links.plain((forTask ?: node).title.orEmpty()).ifBlank { "Reminder" }
        val text = when {
            // What the bar is saying at the same moment, in the same words.
            forTask != null -> if (offsetMin <= 0) "Planned for now" else "Planned ${leadTime(offsetMin)}"
            isEvent -> if (offsetMin <= 0) "Starting now · ${eventWhen(event!!)}" else "${eventWhen(event!!)} · ${leadTime(offsetMin)}"
            // How much warning this one is, because it is not always the only one.
            else -> if (offsetMin <= 0) "It is time" else leadTime(offsetMin)
        }

        val builder = base(context, Reminders.CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (isEvent && forTask == null) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setWhen(expectedAt + offsetMin * 60_000L)
            .setShowWhen(true)
            .setContentIntent(openNode(context, opens))

        // At most three actions show. A task or a sitting: Start focus, Snooze, Done. An event,
        // which has no done state: Open, Snooze.
        if (focusTask != null) {
            builder.addAction(R.drawable.ic_notif_play, "Start focus", startFocus(context, focusTask, tag, offsetMin))
        } else {
            builder.addAction(R.drawable.ic_notif_reminder, "Open", openNode(context, opens))
        }
        builder.addAction(R.drawable.ic_notif_pause, "Snooze ${NotificationPlanner.SNOOZE_MIN} min", snooze(context, nodeId, tag, offsetMin, expectedAt))
        if (!isEvent || forTask != null) {
            builder.addAction(R.drawable.ic_notif_done, "Done", markDone(context, forTask?.id ?: nodeId))
        }
        post(context, tag, offsetMin, builder.build())
    }

    // ---- Deadlines ----

    private suspend fun fireDeadline(context: Context, container: AppContainer, nodeId: String, offsetMin: Int, expectedAt: Long) {
        val node = container.nodes.byId(nodeId)
        val deadline = container.db.propertyDao().valuesForNodeOnce(nodeId)
            .firstOrNull { it.defId == BuiltIns.DEADLINE_DEF_ID }?.vDate
        val zone = ZoneId.systemDefault()
        val wanted = NotificationPlanner.deadlineWanted(
            container.notifySettings.current, offsetMin, expectedAt,
            node?.let { NotificationPlanner.NodeState(it.done, it.deletedAt != null) }, deadline, zone,
        )
        if (!wanted || node == null) return
        val builder = base(context, Reminders.CHANNEL_DEADLINES_ID)
            .setContentTitle(Links.plain(node.title.orEmpty()).ifBlank { "A task" })
            .setContentText(if (offsetMin == NotificationPlanner.DEADLINE_DAY_BEFORE) "Deadline tomorrow" else "Deadline today")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openNode(context, nodeId))
            .addAction(R.drawable.ic_notif_play, "Start focus", startFocus(context, nodeId, nodeId, Reminders.DEADLINE_ID_BASE + offsetMin))
            .addAction(R.drawable.ic_notif_done, "Done", markDone(context, nodeId))
        post(context, nodeId, Reminders.DEADLINE_ID_BASE + offsetMin, builder.build())
    }

    // ---- Planned for today ----

    private suspend fun fireSummary(context: Context, container: AppContainer) {
        if (!container.notifySettings.current.summary) return
        val zone = ZoneId.systemDefault()
        val day = Instant.now().atZone(zone).toLocalDate()
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val dueDefId = container.db.propertyDao().builtInDefIdByName(BuiltIns.DUE_NAME)
        val due = dueDefId?.let { container.db.propertyDao().dueInRangeOnce(it, from, to) }.orEmpty().map {
            NotificationPlanner.DueItem(it.nodeId, Links.plain(it.title.orEmpty()), it.done, it.dueMillis, it.hasTime)
        }
        val events = container.db.eventDao().startingInRangeOnce(from, to).map {
            NotificationPlanner.EventItem(
                nodeId = it.event.nodeId,
                title = Links.plain(it.displayTitle.orEmpty()),
                startUtc = it.event.startUtc,
                allDay = it.event.allDay,
                cancelled = it.event.cancelled,
                forTaskId = it.event.forNodeId,
                forDone = it.forDone,
            )
        }
        val summary = NotificationPlanner.summary(day, zone, due, events) ?: return   // nothing planned: say nothing
        val is24 = android.text.format.DateFormat.is24HourFormat(context)
        fun line(p: NotificationPlanner.Planned) = p.time?.let { "${Clock.format(it, is24)}  ${p.title}" } ?: p.title
        val text = "${summary.count} planned · " + summary.first.joinToString(", ") { it.title } +
            if (summary.count > 3) " and ${summary.count - 3} more" else ""
        val style = NotificationCompat.InboxStyle()
        summary.first.forEach { style.addLine(line(it)) }
        if (summary.count > 3) style.setSummaryText("and ${summary.count - 3} more")
        val builder = base(context, Reminders.CHANNEL_TODAY_ID)
            .setContentTitle("Planned for today")
            .setContentText(text)
            .setStyle(style)
            .setNumber(summary.count)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(
                activity(context, "yantra://today") { putExtra(Reminders.EXTRA_OPEN_HOME, true) }
            )
        post(context, Reminders.SUMMARY_TAG, 0, builder.build())
    }

    // ---- shared ----

    /** The look every one of them shares: the app's mark, tinted in the chosen accent. */
    private fun base(context: Context, channel: String): NotificationCompat.Builder {
        // The bhupura in the status bar is tinted by the system from this colour, so a notification
        // arrives in whatever ink the user chose — and in the system's mode, which is what the shade
        // is drawn in, not the app's (design-system C29).
        val theme = loadThemeController(context)
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notif_reminder)
            .setColor(theme.accent.ink(systemDark).toArgb())
            .setColorized(false)
            .setAutoCancel(true)
    }

    /**
     * The last thing that can go wrong, and it used to go wrong in silence: on a phone where
     * notifications are off, posting does nothing. Three things mean off — see [ReminderReach].
     */
    private fun post(context: Context, tag: String, id: Int, n: android.app.Notification) {
        val reach = ReminderReach.of(context, n.channelId)
        if (!reach.willArrive) {
            ie.shoonya.yantra.Trace.warn("reminder", "fired for ${ie.shoonya.yantra.Trace.id(tag)} and could not be shown: $reach")
            return
        }
        // ReminderReach has just said notifications are allowed, but the permission can be taken
        // away between that check and this line. A receiver that throws is a crash the person
        // never sees the cause of, so a refusal here is logged like the one above.
        try {
            NotificationManagerCompat.from(context).notify(tag, id, n)
        } catch (e: SecurityException) {
            ie.shoonya.yantra.Trace.warn("reminder", "fired for ${ie.shoonya.yantra.Trace.id(tag)} and was refused: ${e.message}")
        }
    }

    /** A launch of MainActivity — the same contract as a widget tap; it resolves the extras. */
    private fun activity(context: Context, uri: String, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            // The data is what keeps two PendingIntents apart; extras do not count.
            data = Uri.parse(uri)
            extras()
        }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openNode(context: Context, nodeId: String) = activity(context, "yantra://open/${Uri.encode(nodeId)}") {
        putExtra(ListWidgetProvider.EXTRA_OPEN_NODE, nodeId)
        putExtra(ListWidgetProvider.EXTRA_OPEN_SMART, false)
    }

    /** Opens the focus timer on [taskId], and takes this notification down on the way. */
    private fun startFocus(context: Context, taskId: String, tag: String, id: Int) =
        activity(context, "yantra://focus/${Uri.encode(taskId)}/${Uri.encode(tag)}/$id") {
            putExtra(Reminders.EXTRA_OPEN_FOCUS_NODE, taskId)
            putExtra(Reminders.EXTRA_DISMISS_TAG, tag)
            putExtra(Reminders.EXTRA_DISMISS_ID, id)
        }

    private fun broadcast(context: Context, action: String, uri: String, extras: Intent.() -> Unit): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).apply {
                this.action = action
                data = Uri.parse(uri)
                extras()
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun markDone(context: Context, taskId: String) =
        broadcast(context, Reminders.ACTION_MARK_DONE, "yantra://done/${Uri.encode(taskId)}") {
            putExtra(Reminders.EXTRA_NODE_ID, taskId)
        }

    private fun snooze(context: Context, nodeId: String, tag: String, offsetMin: Int, expectedAt: Long) =
        broadcast(context, Reminders.ACTION_SNOOZE, "yantra://snooze-tap/${Uri.encode(nodeId)}/$offsetMin") {
            putExtra(Reminders.EXTRA_NODE_ID, nodeId)
            putExtra(Reminders.EXTRA_DISMISS_TAG, tag)
            putExtra(Reminders.EXTRA_OFFSET, offsetMin)
            putExtra(Reminders.EXTRA_AT, expectedAt)
        }

    /**
     * "in 30 minutes", for a reminder ahead of its moment.
     *
     * Rounded to the unit it was chosen in rather than reported exactly: nobody picks "1440 minutes
     * before", they pick a day, and a notification that says 1440 is the app showing its storage.
     */
    private fun leadTime(offsetMin: Int): String = when {
        offsetMin <= 0 -> "It is time"
        offsetMin % 1440 == 0 -> "in ${offsetMin / 1440} ${if (offsetMin == 1440) "day" else "days"}"
        offsetMin % 60 == 0 -> "in ${offsetMin / 60} ${if (offsetMin == 60) "hour" else "hours"}"
        else -> "in $offsetMin minutes"
    }

    /** "14:00" for a timed event, or the plain word for one that owns the whole day. */
    private fun eventWhen(e: ie.shoonya.yantra.data.db.EventEntity): String {
        if (e.allDay) return "All day"
        val start = runCatching { java.time.LocalDateTime.parse(e.startLocal) }.getOrNull()
            ?: return "Now"
        return Clock.format(start.toLocalTime())
    }
}
