package ie.shoonya.yantra.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import androidx.room.InvalidationTracker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ie.shoonya.yantra.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Re-renders placed widgets.
 *
 * A widget goes stale for four reasons, and each has its own trigger here:
 *
 * - **the data changed** — in the app, from another device by sync, from a reminder or the share
 *   sheet. [watch] observes the index tables, so every write reaches the widgets, whoever made it;
 * - **the day changed** — "Today" at 00:01 is yesterday's list. [WidgetDayWorker] fires just after
 *   each local midnight;
 * - **the clock or zone changed** — [WidgetClockReceiver];
 * - **the theme changed** — the theme setter calls [request].
 *
 * Bursts are throttled: a sync that rewrites 200 rows, or typing a title, asks for one render
 * [DEBOUNCE_MS] after the last write rather than 200.
 */
object WidgetRefresh {

    private const val DEBOUNCE_MS = 1_200L

    @Volatile private var pending: Job? = null

    suspend fun refreshListWidgets(context: Context) {
        YantraListWidget().updateAll(context)
        TodayWidget().updateAll(context)
    }

    /**
     * Everything except QuickAdd (static). Called when the app leaves the foreground.
     *
     * Every widget that draws a session belongs here. [BhupuraWidget] was missing, and the cost was
     * not a stale label: its countdown is rendered by the launcher, so a widget nobody re-renders
     * does not freeze — it keeps counting, straight through zero into negative time.
     */
    suspend fun refreshAll(context: Context) {
        refreshListWidgets(context)
        // A calendar widget goes stale on a write it cannot see — an event moved in the app, a
        // task given a due date — and unlike the list widgets it also goes stale on somebody
        // else's calendar, which it watches for itself.
        YantraCalendarWidget().updateAll(context)
        FocusWidget().updateAll(context)
        BhupuraWidget().updateAll(context)
        // The theme can change the quick-add key's colour too.
        QuickAddWidget().updateAll(context)
    }

    /** Throttled [refreshAll]: the last call in a burst wins, [DEBOUNCE_MS] after it. */
    fun request(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        synchronized(this) {
            pending?.cancel()
            pending = scope.launch {
                delay(DEBOUNCE_MS)
                runCatching { refreshAll(app) }
            }
        }
    }

    /** The tables a widget reads. A write to any of them is a reason to re-render. */
    internal val WATCHED = arrayOf(
        "node", "property_value", "smart_list_def", "event", "label", "node_label", "focus_session",
    )

    /**
     * Installed once, by the container. Room's invalidation tracker sees every write, including
     * those made by sync and by background receivers in the same process, so widgets follow the
     * data without each writer having to remember to call us.
     */
    fun watch(context: Context, db: androidx.room.RoomDatabase, scope: CoroutineScope) {
        val app = context.applicationContext
        db.invalidationTracker.addObserver(object : InvalidationTracker.Observer(WATCHED) {
            override fun onInvalidated(tables: Set<String>) = request(app, scope)
        })
        WidgetDayWorker.schedule(app)
    }
}

/**
 * Re-renders every widget just after local midnight, then books the next one.
 *
 * WorkManager rather than an alarm: it survives reboots by itself, needs no exact-alarm permission,
 * and a few minutes' slack after midnight is fine for a list nobody is reading at 00:00.
 */
class WidgetDayWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { WidgetRefresh.refreshAll(applicationContext) }
        schedule(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "yantra-widget-day"

        fun schedule(context: Context) {
            val delay = untilNextDay(ZonedDateTime.now(ZoneId.systemDefault()))
            WorkManager.getInstance(context).enqueueUniqueWork(
                NAME,
                // REPLACE: a zone change moves midnight, and the booking must move with it.
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetDayWorker>()
                    .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                    .build(),
            )
        }

        /**
         * Pure: how long from [now] until a minute past the next local midnight. Computed on the
         * calendar, not as 24h, so the 23- and 25-hour days around a clock change land right.
         */
        fun untilNextDay(now: ZonedDateTime): Duration {
            val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusMinutes(1)
            return Duration.between(now, next)
        }
    }
}

/**
 * The clock jumped or the zone moved: what "today" means may have changed under every widget.
 * Both broadcasts are exempt from the implicit-broadcast limits, so a manifest receiver gets them
 * with the app closed.
 */
class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? App ?: return
        val result = goAsync()
        WidgetDayWorker.schedule(app)
        app.container.appScope.launch {
            try {
                WidgetRefresh.refreshAll(app)
            } finally {
                result.finish()
            }
        }
    }
}
