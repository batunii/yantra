package ie.shoonya.yantra.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentWidth
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ie.shoonya.yantra.App
import ie.shoonya.yantra.MainActivity
import ie.shoonya.yantra.R
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.widget.actions.FocusAction
import ie.shoonya.yantra.domain.sessionClock
import ie.shoonya.yantra.data.format.Markdown
import ie.shoonya.yantra.ui.theme.YantraType

/**
 * Focus-timer widget. The running clock is a RemoteViews Chronometer embedded via
 * [AndroidRemoteViews]: the launcher process renders the ticks, so the widget stays live with zero
 * updates from us — even across force-stop. We re-render only on state transitions (AppContainer
 * collector) and let a WorkManager job finalize a session whose end passes while the process is
 * dead.
 *
 * **It counts the direction the session runs.** [FocusTimer] holds two instruments, and this widget
 * used to draw only one of them: it always asked for a countdown, from `remainingSecs`, which for an
 * open stopwatch is *zero* — so pressing play on the bar and looking at the home screen showed a
 * clock counting down through zero into negative time. A committed session counts down to its
 * promise; an open one counts up from its start. Same as the notification, and for the same reason.
 */
class FocusWidget : GlanceAppWidget() {

    // Not Single: with Single every layout decision is made against the *minimum* size from the
    // provider info, so a widget dragged out to full width was still typeset for a strip. Two
    // layouts are worth having, so Responsive rather than Exact — see WidgetMetrics in ListWidget
    // for the same argument at more length.
    //
    // The regular bucket starts at 190dp because that is where its stack actually fits: header,
    // title, clock, bar and keys come to about 185dp. At 130 it was chosen for widgets it could not
    // hold, and what got cut off the bottom was the keys — the only controls on the thing.
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(180.dp, 70.dp), DpSize(250.dp, 190.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        container.timer.restoreIfNeeded()
        val initialLast = container.focus.lastSession()
            ?.let { it.nodeId to (container.focus.nodeTitle(it.nodeId) ?: "") }
        provideContent {
            // Observed, not snapshotted: a live Glance session ignores update() re-renders, so
            // pause/dismiss taps must recompose via the StateFlow (also closes the start race).
            val state by container.timer.state.collectAsState()
            val last by produceState(initialValue = initialLast, state) {
                if (state == null) {
                    value = container.focus.lastSession()
                        ?.let { it.nodeId to (container.focus.nodeTitle(it.nodeId) ?: "") }
                }
            }
            YantraWidgetTheme(context) { FocusContent(state, if (state == null) last else null) }
        }
    }
}

/**
 * Deliberately still named Pomodoro, and the only thing in the app that is.
 *
 * A launcher stores the `ComponentName` of the provider each placed widget belongs to, so renaming
 * this class breaks every widget already on a home screen — it does not move, it stops resolving,
 * and it has to be placed again. That is why it was called Pomodoro long after the feature stopped
 * being called that: the class name is invisible to the user and the widget disappearing is not.
 *
 * The application id changed in the same commit as this rename, which breaks every one of those
 * bindings regardless. The cost was already being paid, so the name is now the one the rest of the
 * app uses.
 */
class FocusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FocusWidget()
}

/**
 * Type and rhythm for one focus-widget size, on the same argument as the list widget's: a home
 * screen is read at arm's length and in passing, so the clock is the one thing that has to be big.
 */
private data class FocusMetrics(
    val header: TextUnit,
    val title: TextUnit,
    val clock: Float,
    val chip: TextUnit,
    val clockHeight: Dp,
    val pad: Dp,
    /** Side of a transport key. Big enough to hit at arm's length without looking. */
    val key: Dp,
    /** Side of the session mark beside the clock. */
    val mark: Dp,
    val compact: Boolean,
) {
    companion object {
        /** Below this a widget is a strip: room for the clock and the buttons, and nothing else. */
        private val COMPACT = 120.dp

        fun forSize(size: DpSize): FocusMetrics =
            if (size.height < COMPACT) FocusMetrics(
                header = WidgetType.caption, title = WidgetType.rowCompact, clock = 24f, chip = WidgetType.meta,
                clockHeight = 32.dp, pad = WidgetSpace.edgeCompact, key = 38.dp, mark = 24.dp, compact = true,
            ) else FocusMetrics(
                header = WidgetType.caption, title = WidgetType.row, clock = 40f, chip = WidgetType.rowCompact,
                clockHeight = 50.dp, pad = WidgetSpace.edge, key = 46.dp, mark = 34.dp, compact = false,
            )
    }
}

@Composable
private fun FocusContent(state: FocusTimer.State?, last: Pair<String, String>?) {
    val context = LocalContext.current
    val m = FocusMetrics.forSize(LocalSize.current)
    val openFocus = WidgetIntents.intent(context, WidgetIntents.Target.Focus)
    // The family's panel: page ground, the launcher's corner, no ring (C26).
    WidgetPanel(pad = m.pad, onClick = actionStartActivity(openFocus)) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            // A strip is one row, centred in whatever height the launcher gave it.
            verticalAlignment = if (m.compact) Alignment.CenterVertically else Alignment.Top,
        ) {
            when {
                state == null -> IdleContent(last, m)
                // Spent as well as finished: a committed session whose moment has passed is over
                // whether or not anything has closed it yet, and drawing it as live hands the
                // launcher a countdown that will run straight through zero.
                state.isFinished || state.isSpent -> FinishedContent(state, m)
                else -> SessionContent(state, m)
            }
        }
    }
}

/**
 * The session's mark, beside its clock.
 *
 * The widget had the bhupura only as the shape under its buttons, which is the mark doing a
 * container's job — present but not *saying* anything. Here it is the mark itself, and it carries
 * the one thing the clock cannot: the bindu is solid while the session runs and hollow while it is
 * paused, the same distinction the task glyph draws and the notification repeats. So the three
 * surfaces a session appears on now show the same session in the same hand.
 */
@Composable
private fun SessionMarkImage(state: FocusTimer.State, m: FocusMetrics) {
    Image(
        provider = ImageProvider(
            if (state.isRunning) R.drawable.ic_widget_mark else R.drawable.ic_widget_mark_paused
        ),
        contentDescription = null,
        colorFilter = ColorFilter.tint(LocalWidgetPalette.current.accent),
        modifier = GlanceModifier.size(m.mark),
    )
}

@Composable
private fun HeaderText(text: String, m: FocusMetrics, urgent: Boolean = false) {
    // Accent while the clock runs, the effort; neutral when paused (design-system C26).
    WText(text, m.header, WWeight.Bold, pick = { if (urgent) it.accent else it.textDim })
}

@Composable
private fun TitleText(text: String, m: FocusMetrics) {
    // Emphasis markers out: a widget draws one weight and would otherwise print the asterisks.
    WText(Markdown.plain(text).ifBlank { "Focus" }, m.title, WWeight.Medium)
}

/**
 * A transport key: a glyph on a shape.
 *
 * These were words on a tinted rectangle, which is what a widget looked like several Android
 * releases ago. A control on a modern home screen is a *shape* with a mark in it — and rather than
 * borrow Material's expressive vocabulary of clovers and cookies, this uses the shape the app
 * already owns. [primary] gets the filled bhupura, because there is only ever one obvious next
 * action; the rest get the same shape at a tenth of the ink, so the row reads as one family with
 * one thing lit.
 *
 * The glyph is a drawable rather than drawn: Glance has no Canvas, so the widget's marks live in
 * the same vectors the notification's transport uses. Identical geometry, one place to change.
 */
@Composable
private fun TransportKey(
    icon: Int,
    label: String,
    command: String,
    m: FocusMetrics,
    primary: Boolean = false,
) {
    val palette = LocalWidgetPalette.current
    // A round key, the shape law's circle (C21, C26): solid accent for the one obvious next
    // action, the accent's wash for the rest, so the row reads as one family with one thing lit.
    KeyBox(
        size = m.key,
        onClick = actionRunCallback<FocusAction>(actionParametersOf(FocusAction.Command to command)),
        solid = primary,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = label,
            colorFilter = ColorFilter.tint(if (primary) palette.onAccent else palette.accent),
            modifier = GlanceModifier.size(m.key - 22.dp),
        )
    }
}

/** A worded action, for the idle state where there is no transport to key — only an invitation. */
@Composable
private fun ActionChip(label: String, command: String, m: FocusMetrics, filled: Boolean = false) {
    val palette = LocalWidgetPalette.current
    val bg = if (filled) palette.accent else palette.keyFill
    Box(
        modifier = GlanceModifier
            .background(bg)
            // A key, so a capsule — the app's shape law (design-system C26).
            .cornerRadius(KEY_RADIUS)
            .clickable(
                actionRunCallback<FocusAction>(actionParametersOf(FocusAction.Command to command))
            )
            .padding(horizontal = if (m.compact) 12.dp else 15.dp, vertical = if (m.compact) 6.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        WText(
            label, m.chip, WWeight.Bold, modifier = GlanceModifier.wrapContentWidth(),
            pick = { if (filled) it.onAccent else it.accent },
        )
    }
}

@Composable
private fun IdleContent(last: Pair<String, String>?, m: FocusMetrics) {
    if (m.compact) {
        // A strip has room for the task and the one thing to do with it; the eyebrow is dropped
        // rather than squeezed, because stacking it is what pushed the chip out of the widget.
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = GlanceModifier.defaultWeight()) {
                TitleText(last?.second ?: "Pick a task in the app", m)
            }
            if (last != null) {
                Spacer(GlanceModifier.width(10.dp))
                ActionChip("Start 25m", FocusAction.START_LAST, m, filled = true)
            }
        }
        return
    }
    HeaderText("FOCUS", m)
    Spacer(GlanceModifier.height(4.dp))
    TitleText(last?.second ?: "Pick a task in the app", m)
    if (last != null) {
        Spacer(GlanceModifier.height(if (m.compact) 6.dp else 10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            ActionChip("Start 25m", FocusAction.START_LAST, m, filled = true)
        }
    }
}

/**
 * A live session, running or paused.
 *
 * One composable for both, because they differ in three details and not in shape — and when they
 * were two, the paused branch quietly grew its own idea of what an open session's clock says
 * (`remainingSecs`, which for a stopwatch is zero).
 */
@Composable
private fun SessionContent(state: FocusTimer.State, m: FocusMetrics) {
    val context = LocalContext.current
    // One box, one face, whichever way the session is going. Running was a mono Chronometer and
    // paused a Glance Text — which meant the reading changed typeface *and* jumped position every
    // time the transport was pressed, because Glance's TextStyle carries no fontFamily and quietly
    // drops the mono. Both faces now live in widget_focus_clock.xml at a fixed height.
    // The accent while it runs, as on the Bhupura widget and the summary below: a running clock
    // is the person's effort (design-system C26). Paused, the plain ink.
    val palette = LocalWidgetPalette.current
    val (inkDay, inkNight) = palette.argb { if (state.isRunning) it.accent else it.textPrimary }
    val rv = RemoteViews(context.packageName, R.layout.widget_focus_clock).apply {
        // A day/night pair, resolved by the launcher, as every other colour on the widget is.
        setColorInt(R.id.focus_clock_running, "setTextColor", inkDay, inkNight)
        setColorInt(R.id.focus_clock_frozen, "setTextColor", inkDay, inkNight)
        setTextViewTextSize(R.id.focus_clock_running, TypedValue.COMPLEX_UNIT_SP, m.clock)
        setTextViewTextSize(R.id.focus_clock_frozen, TypedValue.COMPLEX_UNIT_SP, m.clock)
        // Left, not centred: this one sits beside a mark in a panel, and a clock that drifts from
        // the title above it reads as a different column.
        setInt(R.id.focus_clock_running, "setGravity", android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START)
        setInt(R.id.focus_clock_frozen, "setGravity", android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START)
        if (state.isRunning) {
            setViewVisibility(R.id.focus_clock_running, android.view.View.VISIBLE)
            setViewVisibility(R.id.focus_clock_frozen, android.view.View.GONE)
            setChronometerCountDown(R.id.focus_clock_running, !state.isOpen)
            setChronometer(
                R.id.focus_clock_running,
                if (state.isOpen) SystemClock.elapsedRealtime() - state.elapsedSecs * 1000L
                else SystemClock.elapsedRealtime() + state.remainingSecs * 1000L,
                null,
                true,
            )
        } else {
            setViewVisibility(R.id.focus_clock_running, android.view.View.GONE)
            setViewVisibility(R.id.focus_clock_frozen, android.view.View.VISIBLE)
            setTextViewText(
                R.id.focus_clock_frozen,
                sessionClock(state.readingSecs),
            )
        }
    }

    if (m.compact) {
        // A strip is the clock and the buttons, and nothing else — which is what the metrics
        // always said and the layout did not do. The mark goes too: at 180dp across it would
        // leave the clock too narrow for "25:00", and Pause against a filled Resume already says
        // whether the session is running.
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AndroidRemoteViews(rv, modifier = GlanceModifier.defaultWeight().height(m.clockHeight))
            Spacer(GlanceModifier.width(10.dp))
            TransportKeys(state, m)
        }
        return
    }

    HeaderText(if (state.isRunning) "FOCUSING" else "PAUSED", m, urgent = state.isRunning)
    Spacer(GlanceModifier.height(2.dp))
    TitleText(state.nodeTitle, m)
    Spacer(GlanceModifier.height(6.dp))
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SessionMarkImage(state, m)
        Spacer(GlanceModifier.width(10.dp))
        AndroidRemoteViews(rv, modifier = GlanceModifier.defaultWeight().height(m.clockHeight))
    }

    // How much of the promise is left, for the instrument that made one. An open session has no
    // denominator, so it gets no bar rather than a bar that means nothing.
    if (!state.isOpen && state.plannedSecs > 0) {
        Spacer(GlanceModifier.height(6.dp))
        LinearProgressIndicator(
            progress = (state.elapsedSecs.toFloat() / state.plannedSecs).coerceIn(0f, 1f),
            modifier = GlanceModifier.fillMaxWidth().height(4.dp),
            color = palette.accent,
            backgroundColor = palette.track,
        )
    }

    Spacer(GlanceModifier.height(10.dp))
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        TransportKeys(state, m)
    }
}

/** The primary key and Stop, shared by the strip's one row and the panel's key row. */
@Composable
private fun TransportKeys(state: FocusTimer.State, m: FocusMetrics) {
    if (state.isRunning) {
        TransportKey(R.drawable.ic_widget_pause, "Pause", FocusAction.PAUSE, m)
    } else {
        // Resume leads when the clock is stopped: it is the only thing you are likely to
        // have come to the home screen to do.
        TransportKey(R.drawable.ic_widget_play, "Resume", FocusAction.RESUME, m, primary = true)
    }
    Spacer(GlanceModifier.width(10.dp))
    TransportKey(R.drawable.ic_widget_stop, "Stop", FocusAction.STOP, m)
}

@Composable
private fun FinishedContent(state: FocusTimer.State, m: FocusMetrics) {
    if (!m.compact) {
        HeaderText("DONE", m)
        Spacer(GlanceModifier.height(2.dp))
        TitleText(state.nodeTitle, m)
        Spacer(GlanceModifier.height(4.dp))
    }
    // In a strip the mark, what you gave and Dismiss share one row.
    Row(
        modifier = if (m.compact) GlanceModifier.fillMaxWidth() else GlanceModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Filled, because a landed bindu is what completion looks like everywhere else in the app.
        Image(
            provider = ImageProvider(R.drawable.ic_widget_mark),
            contentDescription = null,
            colorFilter = ColorFilter.tint(LocalWidgetPalette.current.accent),
            modifier = GlanceModifier.size(m.mark),
        )
        Spacer(GlanceModifier.width(10.dp))
        // What you gave, rather than a tally of sessions: the number the ledger just recorded
        // is more use than the fact that it recorded one.
        WText(
            sessionClock(state.elapsedSecs), m.clock.sp, WWeight.Bold,
            modifier = if (m.compact) GlanceModifier.defaultWeight() else GlanceModifier.wrapContentWidth(),
            pick = { it.accent },
        )
        if (m.compact) {
            Spacer(GlanceModifier.width(10.dp))
            ActionChip("Dismiss", FocusAction.DISMISS, m, filled = true)
        }
    }
    if (!m.compact) {
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            ActionChip("Dismiss", FocusAction.DISMISS, m, filled = true)
        }
    }
}

