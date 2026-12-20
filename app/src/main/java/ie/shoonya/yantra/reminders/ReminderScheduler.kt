package ie.shoonya.yantra.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat

/**
 * Thin AlarmManager wrapper. Exact delivery matters for reminders, so this prefers
 * [AlarmManager.setExactAndAllowWhileIdle]; on API 31/32 the user can revoke
 * SCHEDULE_EXACT_ALARM, in which case a 10-minute [AlarmManager.setWindow] keeps reminders
 * merely approximate instead of silently dropping them (API 33+ uses USE_EXACT_ALARM,
 * auto-granted for reminder apps). Doze rate-limits while-idle alarms (~1/9min per app) —
 * fine for user reminders; aggressive OEM battery managers can still delay delivery.
 */
class ReminderScheduler(private val context: Context) {
    private val am = context.getSystemService(AlarmManager::class.java)

    /**
     * On 31 and 32 this is the user-revocable SCHEDULE_EXACT_ALARM; from 33 it is USE_EXACT_ALARM,
     * auto-granted to alarm apps and never withdrawn. Asking either way costs nothing and keeps
     * one answer to "may this fire on time".
     */
    fun canExact(): Boolean = am.canScheduleExactAlarms()

    fun schedule(alarm: Alarm) = arm(firePendingIntent(alarm.kind, alarm.nodeId, alarm.offsetMin, alarm.atMillis), alarm.atMillis)

    // Extras don't participate in Intent.filterEquals, so atMillis = 0 still matches. The offset
    // does participate, because it is in the data URI — which is the whole point of it being there.
    fun cancel(alarm: Alarm) = am.cancel(firePendingIntent(alarm.kind, alarm.nodeId, alarm.offsetMin, 0L))

    /**
     * A reminder put off by [NotificationPlanner.SNOOZE_MIN], carrying the instant it was originally
     * for so the receiver can still tell whether it has gone stale in the meantime. Its own URI, so
     * snoozing never replaces the planned alarm and a second snooze replaces the first.
     */
    fun snooze(nodeId: String, offsetMin: Int, originalAt: Long, until: Long) {
        val pi = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).apply {
                action = Reminders.ACTION_FIRE
                data = Uri.parse("yantra://snooze/${Uri.encode(nodeId)}/$offsetMin")
                putExtra(Reminders.EXTRA_KIND, AlarmKind.REMIND.name)
                putExtra(Reminders.EXTRA_NODE_ID, nodeId)
                putExtra(Reminders.EXTRA_OFFSET, offsetMin)
                putExtra(Reminders.EXTRA_AT, originalAt)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        arm(pi, until)
    }

    /** Every notification already on screen about [nodeId] — it was finished, deleted or cleared. */
    fun withdraw(nodeId: String) {
        val manager = NotificationManagerCompat.from(context)
        runCatching {
            manager.activeNotifications.filter { it.tag == nodeId }.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    private fun arm(pi: PendingIntent, atMillis: Long) {
        if (canExact()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } else {
            am.setWindow(AlarmManager.RTC_WAKEUP, atMillis, 10 * 60_000L, pi)
        }
    }

    private fun firePendingIntent(kind: AlarmKind, nodeId: String, offsetMin: Int, atMillis: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).apply {
                action = Reminders.ACTION_FIRE
                // Per *alarm* uniqueness via the data URI — stable from the item's id, so arming the
                // same thing twice (two syncs, two devices' edits of one task) replaces rather than
                // duplicates. No requestCode hashing, so no collisions.
                //
                // The offset is in the path because a task can carry several reminders, and two
                // PendingIntents that differ only in an extra are the same PendingIntent as far as
                // AlarmManager is concerned: `Intent.filterEquals` ignores extras.
                //
                // A reminder keeps the un-encoded form it has always had, so alarms armed by an
                // older build are still found and cancelled.
                data = Uri.parse(
                    if (kind == AlarmKind.REMIND) "yantra://reminder/$nodeId/$offsetMin"
                    else "yantra://${kind.scheme}/${Uri.encode(nodeId)}/$offsetMin"
                )
                putExtra(Reminders.EXTRA_KIND, kind.name)
                putExtra(Reminders.EXTRA_NODE_ID, nodeId)
                putExtra(Reminders.EXTRA_OFFSET, offsetMin)
                putExtra(Reminders.EXTRA_AT, atMillis)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
