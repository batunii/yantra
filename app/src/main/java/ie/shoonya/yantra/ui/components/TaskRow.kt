package ie.shoonya.yantra.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.ui.theme.Yantra
import kotlin.math.roundToInt

/**
 * A task row's words: the one place a read-only task title and its meta line are drawn.
 *
 * Anatomy, top to bottom: an optional [lead] on the title's first baseline (the Week's hour, or a
 * running clock) · the title, **up to two lines**, then an ellipsis, struck through line by line
 * when [done] · an optional [trailing] slot at the end of the title row (a list's chevron) · and
 * one [MetaLine] under it — square chips for what needs you, words for the rest — drawn only when
 * there are [meta] parts.
 *
 * What it deliberately does not own is everything a host does differently with its *gestures*:
 * the glyph's column and target, the in-progress band, the swipe and the drag. A list row lays the
 * glyph at the title's top in a 26dp column and is carried by the page; the Week puts it in a
 * margin-wide target and lets a leftward drag reach the pager. Those are [TaskGlyph] plus the
 * host's own modifiers, so every host shares the look and keeps its own hands.
 *
 * Used by every list that shows tasks: the list page's and smart lists' rows (`TextualBlockRow`,
 * read-only), the Week page (`WeekHome.TaskLine`), the calendar rail (`RailRow`, no glyph — the
 * rail arms rather than ticks), Stats' breakdown ([RowDensity.Compact]) and Search's task hits.
 * What the line says, and which part is a chip, is [ie.shoonya.yantra.ui.format.rowMetaParts]
 * with a [ie.shoonya.yantra.ui.format.RowMetaContext] per screen.
 */
/**
 * How much a task row says. [Regular] is a list's row: the 26dp glyph, a title of up to two lines,
 * one meta line. [Compact] is a dense list's (Stats' breakdown): the 20dp glyph, one line, no
 * meta line — the two glyph sizes C24 allows.
 */
enum class RowDensity(val glyph: androidx.compose.ui.unit.Dp, val titleLines: Int, val meta: Boolean) {
    Regular(26.dp, 2, true),
    Compact(20.dp, 1, false),
}

@Composable
fun TaskRowBody(
    taskId: String,
    title: AnnotatedString,
    style: TextStyle,
    done: Boolean,
    /** The meta line's parts — [ie.shoonya.yantra.ui.format.rowMetaParts]. Empty draws no line. */
    meta: List<ie.shoonya.yantra.ui.format.MetaPart> = emptyList(),
    modifier: Modifier = Modifier,
    /** Extra modifiers on the title text itself (inline marks, a 1dp drop to meet the glyph). */
    titleModifier: Modifier = Modifier,
    /** Whether the title travels to the task's page when the row is opened. */
    travels: Boolean = true,
    placeholder: Boolean = false,
    onTitleLayout: (TextLayoutResult) -> Unit = {},
    lead: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    density: RowDensity = RowDensity.Regular,
    /** A line under the title that is not the meta line: a search snippet, the rail's "planned 3×". */
    below: (@Composable () -> Unit)? = null,
) {
    val strike by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = tween(if (done) INK_STRIKE_MS else 160),
        label = "inkStrike",
    )
    val layoutState = androidx.compose.runtime.remember(taskId) {
        androidx.compose.runtime.mutableStateOf<TextLayoutResult?>(null)
    }
    Column(modifier) {
        Row {
            lead?.invoke(this)
            Box(Modifier.weight(1f).alignBy(FirstBaseline)) {
                Text(
                    title,
                    style = style,
                    maxLines = density.titleLines,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        layoutState.value = it
                        onTitleLayout(it)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(titleModifier)
                        .sharedTitle(titleKey(taskId), enabled = travels && !placeholder, text = title.text),
                )
                if (!placeholder) TitleStrike(taskId, layoutState.value, strike)
            }
            trailing?.invoke(this)
        }
        below?.invoke()
        if (density.meta) MetaLine(meta, Modifier.padding(top = 3.dp, end = 4.dp))
    }
}

/**
 * The finished-task pen mark across **every** line of a laid-out title, each measured on its own.
 *
 * The pen travels: line *i* owns the slice of [progress] from `i/n` to `(i+1)/n`, so the stroke runs
 * down the title the way a hand would. Each line seeds its own squiggle from the task id. Shared by
 * [TaskRowBody] and the task page's editable lines, so a struck title looks the same everywhere.
 */
@Composable
fun TitleStrike(taskId: String, layout: TextLayoutResult?, progress: Float) {
    if (progress <= 0f || layout == null || layout.lineCount == 0) return
    val y = Yantra.colors
    val density = LocalDensity.current
    // The "…" a cut line ends with, measured in the title's own style: the strike runs through it
    // and stops there, never on into the empty width the cut text would have had.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = layout.layoutInput.style
    val ellipsis = androidx.compose.runtime.remember(style, measurer) {
        measurer.measure("\u2026", style).size.width.toFloat()
    }
    val fontPx = with(density) { if (style.fontSize.isSp) style.fontSize.toPx() else 0f }
    val lines = layout.lineCount
    repeat(lines) { i ->
        val local = ((progress - i.toFloat() / lines) * lines).coerceIn(0f, 1f)
        if (local > 0f) {
            val strike = strikeSpan(layout, i, ellipsis, fontPx)
            InkStrike(
                taskId = if (i == 0) taskId else "$taskId#$i",
                progress = local,
                darkTheme = y.isDark,
                modifier = Modifier
                    .offset { IntOffset(strike.left.roundToInt(), strike.top.roundToInt()) }
                    .width(with(density) { (strike.right - strike.left).coerceAtLeast(0f).toDp() })
                    .height(with(density) { strike.height.toDp() }),
            )
        }
    }
}

/** Where a line's strike box sits, in the layout's pixels. */
internal data class StrikeBox(val left: Float, val right: Float, val top: Float, val height: Float)

/**
 * The strike box for line [i]: as wide as the words actually drawn — up to the visible end and its
 * "…" when the line was cut — and placed so [InkStrike]'s stroke (drawn at 44% of its box) runs
 * through the middle of the lowercase letters: half an x-height above the baseline, which on this
 * face is about 0.27 of the font size. The line box's own middle sits above that whenever the line
 * height is taller than the type, which is what put the strike over the words.
 */
internal fun strikeSpan(layout: TextLayoutResult, i: Int, ellipsisPx: Float, fontPx: Float): StrikeBox {
    val left = layout.getLineLeft(i)
    var right = layout.getLineRight(i)
    if (layout.isLineEllipsized(i)) {
        val visibleEnd = layout.getLineEnd(i, visibleEnd = true)
        right = layout.getHorizontalPosition(visibleEnd, usePrimaryDirection = true) + ellipsisPx
    }
    right = right.coerceAtMost(layout.size.width.toFloat())
    val top = layout.getLineTop(i)
    val height = layout.getLineBottom(i) - top
    val middle = if (fontPx > 0f) layout.getLineBaseline(i) - fontPx * 0.27f else top + height / 2f
    return StrikeBox(left, right, middle - height * 0.44f, height)
}

/**
 * The task glyph as every task row draws it: 26dp, its three states, priority on the frame (never
 * on a finished task), the swipe traced in its ring. [priority] is the option's *name*; its colour
 * is [priorityInk]'s, so no host can invent a rule of its own.
 */
@Composable
fun TaskGlyph(
    taskId: String,
    done: Boolean,
    inProgress: Boolean,
    onDone: (Boolean) -> Unit,
    swipeProgress: () -> Float,
    priority: String?,
    modifier: Modifier = Modifier,
    density: RowDensity = RowDensity.Regular,
) {
    YantraCheckbox(
        state = when {
            done -> TaskState.DONE
            inProgress -> TaskState.IN_PROGRESS
            else -> TaskState.OPEN
        },
        taskId = taskId,
        onComplete = { onDone(true) },
        onUndo = { onDone(false) },
        tempo = LocalCompletionTempo.current,
        haptics = LocalYantraHaptics.current,
        darkTheme = Yantra.colors.isDark,
        size = density.glyph,
        frameTint = if (done) null else Yantra.colors.priorityInk(priority),
        swipeProgress = swipeProgress,
        modifier = modifier,
    )
}

/** The two priorities that mark a task; anything else marks nothing. */
enum class PriorityLevel { HIGH, MEDIUM }

/** A priority option's name, read as a level — trimmed, without regard to case. */
fun priorityLevel(name: String?): PriorityLevel? = when (name?.trim()?.lowercase()) {
    "high" -> PriorityLevel.HIGH
    "medium" -> PriorityLevel.MEDIUM
    else -> null
}

/**
 * The glyph frame's colour for a priority, by the option's name: crimson for High, amber for
 * Medium, none otherwise — the colour law keeps those two inks for "the world asking".
 */
fun ie.shoonya.yantra.ui.theme.YantraColors.priorityInk(priority: String?): androidx.compose.ui.graphics.Color? =
    when (priorityLevel(priority)) {
        PriorityLevel.HIGH -> overdue
        PriorityLevel.MEDIUM -> warning
        null -> null
    }
