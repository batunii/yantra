package ie.shoonya.yantra.reminders

/**
 * Notification plumbing constants. Reminders are derived from the built-in Due property's
 * offset encoding (see BuiltIns) — the old separate Reminder def ('builtin-reminder') was
 * merged into Due by MIGRATION_3_4, which references it by string literal.
 */
object Reminders {
    /**
     * "Starting now" — a task's, sitting's or event's own reminder. The id is the one the single
     * Reminders channel always had, so whatever somebody set on it in system settings carries over.
     */
    const val CHANNEL_ID = "reminders"

    /** "Planned for today" — the morning summary. Low: it lands in the shade without a sound. */
    const val CHANNEL_TODAY_ID = "planned_today"

    /** "Deadlines" — the day before and the morning of. */
    const val CHANNEL_DEADLINES_ID = "deadlines"

    const val ACTION_FIRE = "ie.shoonya.yantra.action.REMINDER_FIRE"
    const val ACTION_MARK_DONE = "ie.shoonya.yantra.action.REMINDER_MARK_DONE"
    const val ACTION_SNOOZE = "ie.shoonya.yantra.action.REMINDER_SNOOZE"
    const val EXTRA_NODE_ID = "node_id"
    /** Minutes before the due instant — the half of a reminder's identity that is not the node. */
    const val EXTRA_OFFSET = "offset_min"
    const val EXTRA_AT = "at_millis"
    /** An [AlarmKind] name. Absent on alarms armed by older builds, which were all reminders. */
    const val EXTRA_KIND = "kind"

    /**
     * MainActivity: open the focus timer for this task. A notification's "Start focus" — the same
     * route the app's own play buttons take, reached through the launch intent like every other
     * outside target.
     */
    const val EXTRA_OPEN_FOCUS_NODE = "ie.shoonya.yantra.OPEN_FOCUS_NODE"

    /** MainActivity: open Home (the week). The summary's tap. */
    const val EXTRA_OPEN_HOME = "ie.shoonya.yantra.OPEN_HOME"

    /** MainActivity: take this notification down once its action has been followed. */
    const val EXTRA_DISMISS_TAG = "ie.shoonya.yantra.DISMISS_TAG"
    const val EXTRA_DISMISS_ID = "ie.shoonya.yantra.DISMISS_ID"

    /** Notification id for a deadline — kept clear of reminder offsets, which share the node's tag. */
    const val DEADLINE_ID_BASE = 1_900_000_000
    const val SUMMARY_TAG = "yantra:summary"
}
