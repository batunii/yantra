package ie.shoonya.yantra.domain

import ie.shoonya.yantra.data.db.FocusSessionEntity

/**
 * One clock across all your devices, without anything live between them.
 *
 * A session is written to the shared log the moment it starts and again when it ends, so the log
 * already says whether you have a clock running *somewhere*. A device knows which open session is
 * its own (it keeps the id locally); an open session of yours that is not that one is running on
 * another device, and starting a second clock here would record attention you were giving twice.
 * So a start is refused, with the offer to stop that one from here — which writes its closing line
 * at the current time, exactly as if it had been stopped where it runs.
 *
 * Nothing here is real-time: this device learns about the other one's clock only when the log next
 * syncs. A stale lock is the price of that, and the rule below is what keeps it from being forever.
 *
 * **When a lock stops counting.** A device that died, or went offline, with a clock open leaves its
 * opening line behind and nothing to close it. Such a session stops locking:
 *
 * - **Committed** (it has a planned length): [GRACE_MS] after its planned end. The device that owns
 *   it would itself close it as run out on its next start; the hour is for pauses, which the log
 *   cannot see, so a long-paused pomodoro is not freed while it may still be on screen.
 * - **Open** (a stopwatch): [OPEN_STALE_MS] after it started. Nobody times one sitting longer than
 *   that, and four hours is short enough that a phone left in a bag does not lock the laptop all day.
 *
 * A stale session is left as it is in the log — it is not this device's to close silently. "Stop it
 * here" is still how it gets an end.
 *
 * The same rules are in `web/src/focus/lock.ts`. Change both.
 */
object FocusLock {
    const val GRACE_MS = 60 * 60 * 1000L
    const val OPEN_STALE_MS = 4 * 60 * 60 * 1000L

    fun isStale(s: FocusSessionEntity, now: Long): Boolean =
        if (s.plannedSecs > 0) now > s.startedAt + s.plannedSecs * 1000L + GRACE_MS
        else now > s.startedAt + OPEN_STALE_MS

    /**
     * Your clock that is running on another device, or null.
     *
     * [open] is every open session in the log; [hereId] the one this device is timing, if any.
     * Somebody else's session on a shared list is theirs — it never locks you.
     */
    fun elsewhere(
        open: List<FocusSessionEntity>,
        hereId: String?,
        isMine: (FocusSessionEntity) -> Boolean,
        now: Long,
    ): FocusSessionEntity? = open
        .filter { it.endedAt == null && it.id != hereId && isMine(it) && !isStale(it, now) }
        .maxByOrNull { it.startedAt }

    /**
     * What "Stop it here" records as given: the wall clock since it started, and never more than a
     * committed session promised — its own device would have stopped counting there. Pauses are not
     * in the log, so this overcounts a paused session, which is the right way round for a ledger of
     * effort (the same call [FocusTimer.restoreIfNeeded] makes).
     */
    fun credit(s: FocusSessionEntity, now: Long): Int {
        val elapsed = ((now - s.startedAt) / 1000).coerceAtLeast(0).toInt()
        return if (s.plannedSecs > 0) minOf(elapsed, s.plannedSecs) else elapsed
    }

    /** How long it has been going, in whole minutes, for "Running on another device · 25 min". */
    fun minutesIn(s: FocusSessionEntity, now: Long): Int = ((now - s.startedAt) / 60_000).coerceAtLeast(0).toInt()
}
