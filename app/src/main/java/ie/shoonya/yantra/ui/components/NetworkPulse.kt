package ie.shoonya.yantra.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.theme.Yantra
import kotlinx.coroutines.delay
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * A quiet line saying the app is talking to GitHub — and nothing at all when it is not.
 *
 * **Why it is here.** Every network call this app makes it makes on its own initiative: a
 * structural change pushes at once, a burst of edits waits for you to stop typing, a token renews
 * itself, a background pass runs when Android permits. None of it was visible, so "is it saving
 * this?" had no answer on screen, and a slow push looked the same as a broken one and the same as
 * nothing happening.
 *
 * **It never reports failure.** A pass that fails is reported where a person can act on it — the
 * pull-to-sync message, the sync section in Settings — and a red mark in the chrome of every screen
 * over a push that will retry in ninety seconds is alarm without a remedy. This says *something is
 * happening*, which is the question it exists to answer, and stops there.
 */
@Composable
fun NetworkPulse(modifier: Modifier = Modifier) {
    val note = rememberNetworkNoteWithAsk()
    val shown = note?.first
    val held = remember { arrayOfNulls<String>(1) }
    val heldAsk = remember { booleanArrayOf(false) }
    if (note != null) {
        held[0] = note.first
        heldAsk[0] = note.second
    }

    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn() + expandHorizontally(),
        exit = fadeOut() + shrinkHorizontally(),
        modifier = modifier,
    ) {
        val y = Yantra.colors
        // One word — "syncing", "connecting" — in the secondary ink and weight Home's top line
        // uses for it (C22): the network's state is the app's business, and the accent is kept
        // for what is the person's. It was accent here and grey on Home, side by side.
        // It was a pill reading "Syncing with GitHub", and in a header that is the width of a
        // title: "Today Sat 19 Dec" ran into it. The full phrase is kept for a screen reader.
        //
        // The word last shown is held while the pulse leaves, so it fades out as itself rather
        // than collapsing to nothing first; a change of word ("connecting" → "syncing") fades
        // across rather than swapping in one frame.
        val word = (shown ?: held[0]).orEmpty()
        // Read as a value, not from the array inside the content: a capture that changes is what
        // makes the content recompose when the ask is learnt after the word first appeared.
        val ask = note?.second ?: heldAsk[0]
        androidx.compose.animation.AnimatedContent(
            targetState = word.substringBefore(' ').lowercase(),
            transitionSpec = {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(ARRIVE_MS)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(LEAVE_MS))
            },
            label = "networkWord",
        ) { w ->
            Text(
                w,
                style = androidx.compose.ui.text.TextStyle(fontSize = YantraType.meta).merge(networkWordStyle(ask)),
                maxLines = 1,
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .semantics { contentDescription = word },
            )
        }
    }
}

/**
 * What the app is doing over the network right now, in the words of [NetworkWords], or null.
 *
 * Held briefly after the work ends. A sync with nothing to send finishes in milliseconds, and a
 * label that appears and vanishes inside two frames reads as a flicker in the interface rather than
 * as a thing that happened. Worse, it draws the eye without ever being readable. So what is shown
 * lags what is true, on purpose, and only in the direction of staying longer.
 *
 * Apart from [NetworkPulse] so a screen can say it in a line it already has. Home does: its top
 * line is a date and a count, the pill was laid over the end of that line, and with a long date the
 * two were printed on top of each other.
 */
@Composable
fun rememberNetworkNote(): String? = rememberNetworkNoteWithAsk()?.first

/**
 * [rememberNetworkNote] with whether the person asked for the work (see NetworkActivity.asked),
 * held together so the word keeps its colour while it lingers after the work is done.
 */
@Composable
fun rememberNetworkNoteWithAsk(): Pair<String, Boolean>? {
    val container = appContainer()
    val what by container.network.current.collectAsStateWithLifecycle()
    val asked by container.network.asked.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(what, asked) {
        val w = what
        if (w != null) {
            shown = w to asked
        } else if (shown != null) {
            delay(MIN_VISIBLE_MS)
            shown = null
        }
    }
    return shown
}

/** Long enough to read three words, short enough not to outstay a sync that is already done. */
private const val MIN_VISIBLE_MS = 900L

/**
 * How the network's word ("syncing", "connecting") is set, wherever it is said: one place.
 *
 * The accent when the person asked for the work and is waiting on it (a pull, "Sync now", linking);
 * the secondary ink when the app is doing it by itself. The accent means "yours" (design system).
 */
@Composable
fun networkWordStyle(asked: Boolean): androidx.compose.ui.text.SpanStyle =
    androidx.compose.ui.text.SpanStyle(
        color = if (asked) Yantra.colors.accent else Yantra.colors.textSecondary,
        fontWeight = FontWeight.W600,
    )
