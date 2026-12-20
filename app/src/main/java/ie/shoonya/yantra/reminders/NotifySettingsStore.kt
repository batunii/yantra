package ie.shoonya.yantra.reminders

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalTime

/**
 * The Notifications settings, kept on this device.
 *
 * Device-local on purpose: whether a phone buzzes at eight is a fact about the phone, and a tablet
 * on the same workspace may want to be silent. A [StateFlow] so the reminder manager re-plans the
 * moment one is changed.
 */
class NotifySettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<NotifySettings> = _state

    val current: NotifySettings get() = _state.value

    fun update(change: (NotifySettings) -> NotifySettings) {
        val next = change(_state.value)
        prefs.edit()
            .putBoolean(SUMMARY, next.summary)
            .putInt(SUMMARY_AT, next.summaryAt.hour * 60 + next.summaryAt.minute)
            .putBoolean(NOW, next.startingNow)
            .putBoolean(DEADLINES, next.deadlines)
            .apply()
        _state.value = next
    }

    /** Whether the quiet note about exact alarms has been put away. */
    var exactNoteDismissed: Boolean
        get() = prefs.getBoolean(EXACT_NOTE, false)
        set(value) { prefs.edit().putBoolean(EXACT_NOTE, value).apply() }

    private fun read(): NotifySettings {
        val d = NotifySettings()
        val mins = prefs.getInt(SUMMARY_AT, d.summaryAt.hour * 60 + d.summaryAt.minute).coerceIn(0, 24 * 60 - 1)
        return NotifySettings(
            summary = prefs.getBoolean(SUMMARY, d.summary),
            summaryAt = LocalTime.of(mins / 60, mins % 60),
            startingNow = prefs.getBoolean(NOW, d.startingNow),
            deadlines = prefs.getBoolean(DEADLINES, d.deadlines),
        )
    }

    private companion object {
        const val PREFS = "yantra_notifications"
        const val SUMMARY = "summary"
        const val SUMMARY_AT = "summary_at_min"
        const val NOW = "starting_now"
        const val DEADLINES = "deadlines"
        const val EXACT_NOTE = "exact_note_dismissed"
    }
}
