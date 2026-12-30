package ie.shoonya.yantra.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import ie.shoonya.yantra.MainActivity

/**
 * Extras MainActivity resolves into a deep link on launch. Used by every widget tap and by
 * reminder notifications (see MainActivity.targetFrom).
 *
 * **Every widget tap is built here**, for one reason: a PendingIntent is matched by its Intent's
 * action, data, type, class and categories — *not* its extras. Two rows whose Intents differ only
 * in an extra are the same PendingIntent to the system, and the second one's extras overwrite the
 * first's, which is the classic "every row opens the same task" bug. So each target gets its own
 * `yantra://` data URI ([uriFor]), and [WidgetIntentsTest] holds that no two targets share one.
 *
 * All of them go to [MainActivity] with NEW_TASK | SINGLE_TOP: a cold start reads the extras in
 * onCreate, a warm one in onNewIntent, and either way MainActivity consumes them so a rotation
 * cannot replay the tap. A tap on a locked phone is held by the launcher until unlock and then
 * delivered as an ordinary launch.
 */
object WidgetIntents {
    /**
     * Whether [appWidgetId] is one of this app's own widgets. The configure and settings screens
     * are exported, because the launcher must open them, so they can be sent any id by any app;
     * the system's own record of the widget's provider is the only thing that says it is ours.
     */
    fun isOurs(context: Context, appWidgetId: Int): Boolean =
        appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.packageName == context.packageName
        }.getOrDefault(false)

    const val EXTRA_OPEN_NODE = "ie.shoonya.yantra.OPEN_NODE"
    const val EXTRA_OPEN_SMART = "ie.shoonya.yantra.OPEN_SMART"
    const val EXTRA_OPEN_FOCUS = "ie.shoonya.yantra.OPEN_FOCUS"

    /**
     * The calendar, on a given day — an ISO date, `2026-09-18`.
     *
     * A date rather than a node id because the thing being opened is a **day**: the calendar
     * widget's heading, its column headings and its empty days all point here, and none of them
     * is about a particular event.
     */
    const val EXTRA_OPEN_CALENDAR = "ie.shoonya.yantra.OPEN_CALENDAR"

    /** Every place a widget can send you. */
    sealed interface Target {
        data class Node(val id: String, val smart: Boolean) : Target
        data object Focus : Target
        data class Calendar(val isoDate: String) : Target
        data class QuickAdd(val nodeId: String?, val smart: Boolean, val widgetId: Int) : Target
        data class Settings(val widgetId: Int, val isToday: Boolean = false, val isCalendar: Boolean = false) : Target
        data class Configure(val widgetId: Int) : Target
        data object App : Target
    }

    /** Pure: the identity of a target's PendingIntent. Distinct targets, distinct URIs. */
    fun uriFor(target: Target): String = when (target) {
        // Encoded: an id is ours, but a path segment that ever contained a `/` or `?` would merge
        // two targets into one URI.
        is Target.Node -> "yantra://${if (target.smart) "view" else "node"}/${enc(target.id)}"
        Target.Focus -> "yantra://focus"
        is Target.Calendar -> "yantra://calendar/${target.isoDate}"
        // Per widget as well as per list: two quick-add keys for one list on two widgets are the
        // same act, but keyed apart they can never inherit each other's extras.
        is Target.QuickAdd -> "yantra://quickadd/${target.widgetId}/${enc(target.nodeId ?: "-")}"
        is Target.Settings -> "yantra://widgetsettings/${target.widgetId}"
        is Target.Configure -> "yantra://widgetconfig/${target.widgetId}"
        Target.App -> "yantra://home"
    }

    fun intent(context: Context, target: Target): Intent = when (target) {
        is Target.Node -> app(context, target).putExtra(EXTRA_OPEN_NODE, target.id)
            .putExtra(EXTRA_OPEN_SMART, target.smart)
        Target.Focus -> app(context, target).putExtra(EXTRA_OPEN_FOCUS, true)
        is Target.Calendar -> app(context, target).putExtra(EXTRA_OPEN_CALENDAR, target.isoDate)
        Target.App -> app(context, target)
        is Target.QuickAdd -> Intent(context, QuickAddActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            target.nodeId?.let {
                putExtra(QuickAddActivity.EXTRA_TARGET_NODE, it)
                putExtra(QuickAddActivity.EXTRA_TARGET_IS_SMART, target.smart)
            }
            data = Uri.parse(uriFor(target))
        }
        is Target.Settings -> Intent(context, WidgetSettingsActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(WidgetSettingsActivity.EXTRA_WIDGET_ID, target.widgetId)
            putExtra(WidgetSettingsActivity.EXTRA_IS_TODAY, target.isToday)
            putExtra(WidgetSettingsActivity.EXTRA_IS_CALENDAR, target.isCalendar)
            data = Uri.parse(uriFor(target))
        }
        is Target.Configure -> Intent(context, WidgetConfigActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, target.widgetId)
            data = Uri.parse(uriFor(target))
        }
    }

    /** java.net rather than android.net.Uri.encode, so [uriFor] runs in a plain JVM test. */
    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    private fun app(context: Context, target: Target): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse(uriFor(target))
        }
}
