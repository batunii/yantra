package ie.shoonya.yantra.domain

import java.util.Locale
import kotlin.random.Random

/**
 * What the always-on focus view draws, quantised to the minute.
 *
 * The timer ticks once a second and every other clock in the app follows it. The ambient view must
 * not: its whole reason to exist is that a still screen on an OLED panel costs almost nothing, and a
 * screen that redraws once a second is not still. So the view never reads [FocusTimer.State]
 * directly. It reads this, through `distinctUntilChanged`, and this is built only from values that
 * change once a minute — the minute count, a progress fraction rounded down to whole minutes, the
 * run/pause flag and the task. Sixty ticks of the timer make one frame.
 *
 * "Aligned to the minute" means the session's minute, not the wall clock's: the number on screen is
 * minutes of this session, so it changes exactly when that number does — the second a countdown
 * crosses 24:00, not at :00 on the phone's clock.
 *
 * The clock itself is not drawn from this: the view shows the full time, seconds and all (asked for
 * on the phone), from a Text of its own that reads the timer and is the only thing to redraw each
 * second. [numeral] and [unit] are kept for the minute-level reading and its tests.
 */
data class AmbientFrame(
    val nodeId: String,
    val title: String,
    /** The big number: whole minutes under an hour ("24"), `H:MM` from an hour up ("1:05"). */
    val numeral: String,
    /** The small word after the numeral — "min" under an hour, nothing once it reads `H:MM`. */
    val unit: String,
    /** The one-word caption under the numeral: what the number is, or that the clock is paused. */
    val caption: String,
    /** The session arc, 0..1, moved only in whole-minute steps. */
    val progress: Float,
    /** The minute this frame is for. Changes once a minute; the burn-in shift is keyed on it. */
    val minute: Int,
) {
    companion object {
        const val PAUSED = "paused"
    }
}

/**
 * The frame for [state], or null when there is nothing for the ambient view to watch — no session,
 * or one that has just finished, which is the ambient view's cue to step aside for the Done screen.
 */
fun ambientFrame(state: FocusTimer.State?): AmbientFrame? {
    if (state == null || state.isFinished) return null
    val countdown = !state.isOpen
    // A countdown rounds up: with 24:30 left, "25 min left" is the honest reading, and it says
    // "1" for the final minute rather than "0" while there is still time on the clock. A stopwatch
    // rounds down: four minutes given is four until the fifth is complete.
    val minutes = if (countdown) (state.remainingSecs.coerceAtLeast(0) + 59) / 60
    else state.elapsedSecs.coerceAtLeast(0) / 60
    val givenMinutes = if (countdown) ((state.plannedSecs - state.remainingSecs).coerceAtLeast(0)) / 60
    else minutes
    // The same arc the focus screen draws — a countdown's share of its promise, a stopwatch's hour
    // — but stepped, so it moves when the numeral moves and not in between.
    val progress = if (countdown) {
        if (state.plannedSecs <= 0) 0f
        else (givenMinutes * 60f / state.plannedSecs).coerceIn(0f, 1f)
    } else (givenMinutes / 60f).coerceIn(0f, 1f)
    return AmbientFrame(
        nodeId = state.nodeId,
        title = state.nodeTitle,
        numeral = ambientNumeral(minutes),
        unit = if (minutes < 60) "min" else "",
        caption = when {
            !state.isRunning -> AmbientFrame.PAUSED
            countdown -> "left"
            else -> "focused"
        },
        progress = progress,
        minute = givenMinutes,
    )
}

/** Whole minutes under an hour; `H:MM` from an hour up. Device locale, as [sessionClock] has it. */
fun ambientNumeral(minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    val l = Locale.getDefault()
    return if (m < 60) String.format(l, "%d", m)
    else String.format(l, "%d:%02d", m / 60, m % 60)
}

/**
 * Burn-in protection: the whole cluster takes one small step of a random walk at every minute frame.
 *
 * A static image held for an hour at the same pixels is how an OLED panel learns a ghost. Moving a
 * few dp each minute spreads the wear without ever reading as motion — the step happens at the same
 * instant the numeral changes, so it is part of that one redraw, not a second one.
 *
 * Each axis steps by -[STEP_DP], 0 or +[STEP_DP], and is held within ±[BOUND_DP]. A step that would
 * leave the box reflects off its edge instead, so the walk keeps moving rather than parking against
 * a wall for minutes at a time (which would be the same pixels again).
 */
object BurnIn {
    const val STEP_DP = 2f
    const val BOUND_DP = 8f

    data class Shift(val xDp: Float = 0f, val yDp: Float = 0f)

    fun step(from: Shift, random: Random): Shift =
        Shift(axis(from.xDp, random), axis(from.yDp, random))

    private fun axis(v: Float, random: Random): Float {
        val delta = (random.nextInt(3) - 1) * STEP_DP
        val next = v.coerceIn(-BOUND_DP, BOUND_DP) + delta
        return when {
            next > BOUND_DP -> v - STEP_DP
            next < -BOUND_DP -> v + STEP_DP
            else -> next
        }.coerceIn(-BOUND_DP, BOUND_DP)
    }
}
