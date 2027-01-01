package ie.shoonya.yantra.ui.focus

import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ie.shoonya.yantra.App
import ie.shoonya.yantra.BuildConfig
import ie.shoonya.yantra.data.db.FocusSessionEntity
import ie.shoonya.yantra.domain.AmbientFrame
import ie.shoonya.yantra.domain.BurnIn
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.domain.ambientFrame
import ie.shoonya.yantra.domain.sessionClock
import ie.shoonya.yantra.ui.theme.MonoLarge
import ie.shoonya.yantra.ui.theme.SuperTasksTheme
import ie.shoonya.yantra.ui.theme.ThemeMode
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.loadThemeController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.random.Random

/**
 * The always-on focus view: the running session, on black, at the lowest brightness that still
 * reads, until it is touched.
 *
 * **Why this is an in-app screen and not the phone's own AOD.** A third-party app cannot draw on
 * Samsung's (or anyone's) system always-on display; that surface belongs to the OS. What TickTick
 * calls its AOD mode is exactly this: a full-screen view that keeps the screen on, dark enough that
 * an OLED panel is mostly switched off.
 *
 * **Why an activity and not a composable inside the focus screen.** Three reasons, the first being
 * the one that matters for battery:
 *
 * 1. Launching it puts [ie.shoonya.yantra.MainActivity] into `onStop`. Every screen there collects
 *    with `collectAsStateWithLifecycle`, so the whole app UI — the focus screen and its once-a-second
 *    clock included — stops composing while this is up. An overlay inside the focus screen would sit
 *    under a parent that still recomposes every second, because that parent reads the timer.
 * 2. Keep-screen-on, the brightness override, the preferred display mode and the hidden system bars
 *    are all attributes of *this* window. Leaving — by touch, back, the session ending or the process
 *    dying — destroys the window and puts every one of them back. Nothing has to remember to undo
 *    them, and nothing can forget to.
 * 3. A pure-black window background before the first frame, whatever the app's theme is.
 *
 * **What it does not do.** It does not show over the lock screen (not needed, and a timer is not
 * worth weakening the lock for), and it invents no alarm path: when a session ends, the timer and
 * [ie.shoonya.yantra.domain.FocusSessionService] announce it exactly as they always do, and this
 * view simply finishes, which drops you back on the focus screen's Done state at normal brightness.
 */
class AmbientFocusActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as App).container
        // Nothing to watch — a stale intent, or a session that ended between the tap and now.
        if (ambientFrame(container.timer.state.value) == null) {
            finish()
            return
        }
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = AMBIENT_BRIGHTNESS
            lowestRefreshMode()?.let { preferredDisplayModeId = it }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        val theme = loadThemeController(this)
        setContent {
            // OLED whatever the app's mode: the view is black by definition, and this keeps the
            // accent's dark-surface value and the neutral ink's dark step under it.
            SuperTasksTheme(mode = ThemeMode.OLED, accent = theme.accent, iconStyle = theme.iconStyle) {
                AmbientFocus(
                    timer = container.timer,
                    sessionsFor = { container.focus.forNode(it) },
                    onExit = ::finish,
                )
            }
        }
    }

    /**
     * The panel's slowest mode at its current resolution — on a 120 Hz phone, usually 60 or lower.
     *
     * A still image does not need the panel refreshing twice as often as a normal phone, and on
     * panels without their own variable-refresh this is the difference between idling and not.
     * Panels that already drop to 1–10 Hz on static content will ignore a request for more.
     */
    private fun lowestRefreshMode(): Int? {
        val d = display ?: return null
        val now = d.mode
        return d.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .minByOrNull { it.refreshRate }
            ?.modeId
    }

    companion object {
        /**
         * Window brightness while ambient — a fraction of the panel's range, not of the user's
         * setting. 0.06 was unreadable on the phone (S24, lit room). An OLED panel spends its power
         * on lit pixels and this screen lights very few of them, so the saving is in the black, not
         * in a dim numeral: the numeral can afford to be read.
         */
        const val AMBIENT_BRIGHTNESS = 0.3f

        fun start(context: Context) {
            context.startActivity(Intent(context, AmbientFocusActivity::class.java))
        }
    }
}

/** Ink on black. Greys, not the accent: the panel lights as few subpixels as it can. */
private val NumeralInk = Color.White.copy(alpha = 0.85f)
private val QuietInk = Color.White.copy(alpha = 0.55f)
/** The glyph — frame, track and arc together — at the same dim as the numeral. */
private const val GLYPH_ALPHA = 0.7f

@Composable
private fun AmbientFocus(
    timer: FocusTimer,
    sessionsFor: (String) -> Flow<List<FocusSessionEntity>>,
    onExit: () -> Unit,
) {
    // Sixty timer ticks become one frame here — see AmbientFrame. Apart from AmbientClock, which
    // reads the timer for its own few glyphs, nothing below recomposes more than once a minute.
    val frames = remember(timer) { timer.state.map(::ambientFrame).distinctUntilChanged() }
    val first = remember(timer) { ambientFrame(timer.state.value) }
    val frame by frames.collectAsStateWithLifecycle(initialValue = first)

    // Debug builds log each composition, so "nothing recomposes every second" can be checked on the
    // phone in a minute of `adb logcat -s YantraAmbient` rather than taken on trust.
    if (BuildConfig.DEBUG) SideEffect { Log.d(TAG, "composed: ${frame?.numeral} ${frame?.caption}") }

    val shown = frame
    if (shown == null) {
        // Finished or gone. Step aside; the focus screen underneath is already showing Done.
        LaunchedEffect(Unit) { onExit() }
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val sessions by remember(shown.nodeId) { sessionsFor(shown.nodeId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val dayCounts = remember(sessions) {
        groupSessionsByDay(
            sessions.filter { it.actualSecs != null }.map { java.time.Instant.ofEpochMilli(it.startedAt) }
        )
    }

    // One step of the burn-in walk per minute frame — the same instant the numeral changes, so
    // the shift is part of that one redraw rather than a second one.
    var shift by remember { mutableStateOf(BurnIn.Shift()) }
    LaunchedEffect(shown.minute) { shift = BurnIn.step(shift, Random.Default) }
    val density = LocalDensity.current

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Any touch leaves — a tap, the start of a swipe, a palm. The view has nothing to
            // operate, so there is nothing a touch could mean except "I am back".
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onExit()
                }
            }
            .semantics { contentDescription = "Always-on focus view. Tap to return." },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // Read in the layout phase, so a shift moves the cluster without recomposing it.
            Modifier.offset {
                with(density) { IntOffset(shift.xDp.dp.roundToPx(), shift.yDp.dp.roundToPx()) }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The focus glyph itself — the docs in YantraFocus already call it fit for an always-on
            // view as it is, still and hairline. Reduced motion, so nothing it draws can animate
            // here; the arc arrives already stepped to the minute; and the whole of it at 42%, so
            // the coral arc is a dim coral rather than a lit one.
            YantraFocusGlyph(
                dayCounts = dayCounts,
                sessionProgress = shown.progress,
                onBreak = false,
                darkTheme = true,
                reducedMotion = true,
                modifier = Modifier.size(200.dp).graphicsLayer { alpha = GLYPH_ALPHA },
            )
            // The full time, seconds and all — asked for on the phone ("just add the full time").
            // Its own composable reading the timer, so only these few glyphs redraw each second;
            // the glyph, the caption and the burn-in shift stay on the minute frame.
            AmbientClock(timer, Modifier.padding(top = 28.dp))
            Text(
                shown.caption,
                style = YantraTextStyles.instrument,
                color = QuietInk,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                shown.title.ifBlank { "Untitled task" },
                fontSize = YantraType.meta,
                color = QuietInk,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 18.dp),
            )
        }
    }
}

/**
 * The session's clock as the focus screen shows it (`24:31`, `1:05:09`) — remaining for a
 * countdown, given for a stopwatch. Reads the timer itself, so its once-a-second change recomposes
 * this Text and nothing around it.
 */
@Composable
private fun AmbientClock(timer: FocusTimer, modifier: Modifier = Modifier) {
    val secs by remember(timer) {
        timer.state.map { st ->
            if (st == null) 0 else if (st.isOpen) st.elapsedSecs else st.remainingSecs.coerceAtLeast(0)
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0)
    Text(
        sessionClock(secs),
        // The instrument's own size and figures, at the family's lightest weight: the fewest lit
        // pixels that still read as the timer.
        style = MonoLarge.copy(fontWeight = FontWeight.W400),
        color = NumeralInk,
        modifier = modifier,
    )
}

private const val TAG = "YantraAmbient"
