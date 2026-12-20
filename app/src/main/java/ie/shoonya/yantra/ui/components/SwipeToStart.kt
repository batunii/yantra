package ie.shoonya.yantra.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How far right a finger travels to commit a swipe-to-start on a row. */
val SWIPE_COMMIT = 72.dp

/**
 * **The one swipe-to-start** (R4): a rightward swipe on a task puts it in progress, or takes it
 * out. Shared by every task row — the Week's lines, a list page's rows — and the task page's own
 * glyph, so the gesture feels the same everywhere.
 *
 * - **Rightward only.** The pointer is claimed only once the drag is plainly going right; a
 *   leftward one is left alone, so it reaches whatever is behind (the Week's pager).
 * - Past [SWIPE_COMMIT] (72dp) it commits, with one haptic tick when it would; it travels to 1.25×
 *   at most and springs back (0.7) if let go short.
 * - **Nothing slides.** What moves is the ring inside the glyph ([progress] → `TaskGlyph`'s
 *   `swipeProgress`) and the in-progress wash ([Modifier.startedWash]'s `swipe`).
 * - On a commit that *starts* the task, the traced ring is held until the state arrives, then let
 *   go (see [handOverRing]), so the ring is drawn once. Stopping lets go at once.
 *
 * Use: `val swipe = rememberSwipeToStart(id, inProgress, onToggle)`, then
 * `Modifier.swipeToStart(swipe, enabled)` on the row and `swipe.progress` to the glyph.
 */
@Stable
class SwipeToStartState internal constructor(
    internal val x: Animatable<Float, AnimationVector1D>,
    internal val commitAt: Float,
    internal val scope: CoroutineScope,
    internal val haptics: YantraHaptics?,
    internal val inProgress: State<Boolean>,
    internal val onToggle: State<(Boolean) -> Unit>,
) {
    internal var armed = false

    /** 0..1 of the way to a commit. Read it in draw (it changes every frame of a swipe). */
    val progress: () -> Float = { (x.value / commitAt).coerceIn(0f, 1f) }
}

@Composable
fun rememberSwipeToStart(
    key: Any,
    inProgress: Boolean,
    onToggle: (Boolean) -> Unit,
    commitAt: Dp = SWIPE_COMMIT,
): SwipeToStartState {
    val scope = rememberCoroutineScope()
    val haptics = LocalYantraHaptics.current
    val px = with(LocalDensity.current) { commitAt.toPx() }
    // The gesture is keyed on [key], so it is not rebuilt when the state changes: it reads the
    // current state and callback through these, or every swipe would see the first one's.
    val now = rememberUpdatedState(inProgress)
    val toggle = rememberUpdatedState(onToggle)
    val x = remember(key) { Animatable(0f) }
    return remember(key, px, haptics) { SwipeToStartState(x, px, scope, haptics, now, toggle) }
}

/** The swipe of [state] on this row. [enabled] false (a done task, a row with nothing to toggle) adds nothing. */
fun Modifier.swipeToStart(state: SwipeToStartState, enabled: Boolean = true): Modifier =
    if (!enabled) this else pointerInput(state) {
        val back = spring<Float>(dampingRatio = 0.7f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                if (over > 0f) change.consume()
            }?.let { start ->
                val finished = horizontalDrag(start.id) { change ->
                    val next = (state.x.value + change.positionChange().x).coerceIn(0f, state.commitAt * 1.25f)
                    change.consume()
                    if (!state.armed && next >= state.commitAt) {
                        state.armed = true
                        state.haptics?.tick()
                    } else if (state.armed && next < state.commitAt) {
                        state.armed = false
                    }
                    state.scope.launch { state.x.snapTo(next) }
                }
                val commit = finished && state.x.value >= state.commitAt
                state.armed = false
                state.scope.launch {
                    if (!commit) {
                        // Nothing was claimed, so the mark is taken back.
                        state.x.animateTo(0f, back)
                        return@launch
                    }
                    val starting = !state.inProgress.value
                    state.onToggle.value(starting)
                    if (starting) handOverRing(state.x, state.commitAt) { state.inProgress.value }
                    else state.x.snapTo(0f)
                }
            }
        }
    }

/**
 * Hands a committed swipe over to the glyph without letting go of the ring in between.
 *
 * The drag and the state each drive the same circle — the glyph draws whichever is further along —
 * so the ring only ever has to be drawn once per swipe. On commit the traced value is held at full
 * while the write goes round the database and comes back as state; the glyph snaps its own ring to
 * full on arrival (see YantraCheckbox), and only then is the drag released — with both at 1f,
 * nothing on screen moves. If the write never lands, the ring lets go after 1.5s rather than
 * staying lit for a state that is not there.
 */
internal suspend fun handOverRing(swipe: Animatable<Float, *>, commitAt: Float, started: () -> Boolean) {
    swipe.snapTo(commitAt)
    kotlinx.coroutines.withTimeoutOrNull(1_500) {
        snapshotFlow(started).first { it }
        // One frame for the glyph's own transition effect to run and take the ring over.
        withFrameNanos { }
    }
    swipe.snapTo(0f)
}
