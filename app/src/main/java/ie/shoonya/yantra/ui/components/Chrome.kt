package ie.shoonya.yantra.ui.components

import ie.shoonya.yantra.ui.theme.YantraTextStyles
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import ie.shoonya.yantra.ui.theme.YantraDisplay
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.AppMark
import ie.shoonya.yantra.ui.theme.YantraType

/** What is behind an [IconKey]'s mark. */
enum class KeyFill {
    /** A bare mark; the press shows as a round ripple. */
    None,
    /** The raised `tileWarm` disc every control is found by (NavCircle). */
    Quiet,
    /** The accent's wash (`accentFill`): a key that is on, or the one act. */
    Accent,
}

/**
 * **The one round key**: a mark in a circular press area (R14). Every "mark you press" is this —
 * the nav circle, the bar keys, a row's remove ×, a month arrow, a play key.
 *
 * - [drawn] is the visible disc (only drawn when [fill] is not [KeyFill.None]); [target] is the
 *   press, at least 48dp unless the host lays a smaller one out on purpose (the 38dp nav circle in
 *   a bar that widens its press itself).
 * - The mark is [markSize] (one of [YantraIcons]' three) in [tint], which defaults to
 *   `textSecondary` on a Quiet disc, the accent on an Accent one, and `textMuted` bare.
 * - [on] says "selected" to TalkBack; [onClick] null makes it a picture of a key.
 */
@Composable
fun IconKey(
    mark: YantraMark,
    contentDescription: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    fill: KeyFill = KeyFill.None,
    drawn: Dp = 38.dp,
    target: Dp = 48.dp,
    markSize: Dp = YantraIcons.Medium,
    tint: Color? = null,
    onClickLabel: String? = null,
    on: Boolean = false,
) {
    val y = Yantra.colors
    val ground = when (fill) {
        KeyFill.None -> Color.Transparent
        // The system's two fills, not a third and fourth of its own (design-system C25).
        KeyFill.Quiet -> y.tileWarm
        KeyFill.Accent -> y.accentFill
    }
    val ink = tint ?: when (fill) {
        KeyFill.None -> y.textMuted
        KeyFill.Quiet -> y.textSecondary
        KeyFill.Accent -> y.accentGlow
    }
    Box(
        modifier
            .size(maxOf(target, drawn))
            // Clipped, so the press ripple is the circle and not the square it is drawn in.
            .clip(CircleShape)
            .let {
                if (onClick != null) it.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else it
            }
            .let { if (on) it.semantics { selected = true } else it },
        contentAlignment = Alignment.Center,
    ) {
        if (fill != KeyFill.None) Box(Modifier.size(drawn).background(ground, CircleShape))
        YantraIcon(mark, size = markSize, tint = ink, contentDescription = contentDescription)
    }
}

/**
 * The app's one nav/action button: a small `tileWarm` circle — [IconKey] with a Quiet 38dp disc
 * whose press is the disc itself. Round rather than a rounded square so header chrome reads as
 * chrome.
 */
@Composable
fun NavCircle(
    contentDescription: String?,
    onClick: (() -> Unit)? = null,
    accent: Boolean = false,
    size: Dp = 38.dp,
    /** Ignored: a circle's mark is always Medium (§2). Kept for positional callers. */
    @Suppress("UNUSED_PARAMETER") iconSize: Dp = 19.dp,
    /**
     * The mark, where one exists for it — ICONS.md §1.
     *
     * Last, because `NavCircle` is called positionally with the icon first all over the app.
     */
    mark: YantraMark? = null,
    modifier: Modifier = Modifier,
) {
    if (mark == null) {
        NavCircleSurface(onClick = onClick, accent = accent, size = size, modifier = modifier) {}
        return
    }
    IconKey(
        mark = mark,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        fill = if (accent) KeyFill.Accent else KeyFill.Quiet,
        drawn = size,
        target = size,
    )
}

/** [NavCircle]'s surface with arbitrary content — for glyphs that aren't an [ImageVector]. */
@Composable
fun NavCircleSurface(
    onClick: (() -> Unit)? = null,
    accent: Boolean = false,
    size: Dp = 38.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val y = Yantra.colors
    Box(
        modifier
            .size(size)
            // Clipped, so the press ripple is the circle and not the square it is drawn in. It was
            // a square all along; at 38dp on a dark page nobody saw the corners.
            .clip(CircleShape)
            .background(
                // The system's two fills, not a third and fourth of its own (design-system C25).
                if (accent) y.accentFill else y.tileWarm,
                CircleShape,
            )
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Fades the trailing edge of a horizontally-scrolling row to transparent. A row that simply
 * gets cut off at the screen edge looks broken; one that dissolves reads as "there's more,
 * scroll me". Needs an offscreen layer so [BlendMode.DstIn] has an alpha channel to punch.
 */
fun Modifier.horizontalFadingEdge(width: Dp = 28.dp): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fade = width.toPx().coerceAtMost(size.width)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startX = size.width - fade,
                endX = size.width,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * A void with nothing in it reads as a bug; a void with one quiet mark in it reads as done.
 * The mark is the bhupura, drawn faintly — the same shape as the icon, the task glyph and the focus
 * glyph, so an empty list is stamped with the app rather than decorated with a stock sparkle.
 */
@Composable
fun ComposedEmpty(
    line: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    /**
     * The drawing above the sentence. The quiet app mark unless a screen has a reason for its own
     * (Focus draws the mark larger, because the screen is otherwise empty) — design-system C17.
     */
    mark: (@Composable () -> Unit)? = null,
) {
    val y = Yantra.colors
    Column(
        // Arrives rather than blinks on: an empty screen is usually one that just emptied, and the
        // sentence rising into place is the app noticing with you. Again when the sentence changes.
        modifier.risesIn(line).fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (mark != null) mark() else AppMark(
            Modifier.size(34.dp),
            tint = y.checkOutline.copy(alpha = 0.55f),
            checkTint = y.accent.copy(alpha = 0.45f),
        )
        // The one sentence on an empty screen is read, not glanced at, so it takes the paragraph
        // size rather than the metadata one; centred because the mark above it is.
        Text(
            line,
            style = MaterialTheme.typography.bodyMedium,
            color = y.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = PAGE_MARGIN),
        )
        // The screen's one next action is a button, so it is *the* button (§6) — not a pill a
        // third of a finger tall.
        if (action != null && onAction != null) {
            YantraButton(action, onAction, tone = ButtonTone.Soft)
        }
    }
}

/**
 * The bar at the top of a screen, and — for a screen that does not scroll — its large title.
 *
 * ## Why the top of the screen is mostly empty
 *
 * A phone this size cannot be operated one-handed at the top. The thumb reaches the bottom two
 * thirds comfortably and the top corner not at all, which is the whole reason One UI puts a screen's
 * name in a tall band that scrolls away and its controls near the bottom: the part you cannot reach
 * is spent on something you only ever read.
 *
 * So the rule this encodes, and the one to keep when adding a screen:
 *
 *  - **The title is big, and it is not a control.** It occupies the unreachable band on purpose.
 *  - **Nothing in the expanded band is tappable** except the back circle, which is a courtesy —
 *    the real way back is the system gesture, which needs no target at all.
 *  - **Actions live at the bottom**, in the bar or the cluster, where the thumb already is.
 *
 * ## Nothing above a scrolling list changes height during a scroll
 *
 * The bar is one fixed height, always. A screen that scrolls does not let this draw the large
 * title ([largeTitle] = false): it puts [LargeTitle] in as the first thing *in* its scrolling
 * content, so the title moves 1:1 with the finger and goes away under the bar like anything else.
 * [collapsed] then only fades the small title in the bar — from [TitleScroll.past].
 *
 * The large title used to sit here and fold with an animated height change, driven by drag deltas.
 * That resized the scroll viewport mid-gesture: the content jumped under the finger and the page
 * felt like it was scrolling itself. It is also why the fold could not simply read the list's
 * position (folding gave height back, the content clamped, the fold reopened, several times a
 * second). With the title inside the list and the bar a constant height, there is no such loop:
 * the small title's fade changes nothing anything scrolls, so reading the position is safe.
 *
 * A screen that does not scroll under its header (the calendar's month, a widget's settings)
 * keeps [largeTitle] = true, and may fold it on something that is not a scroll — the calendar
 * folds it for the hour views.
 *
 * The node page keeps its own band rather than using this, built on the same rule.
 */
@Composable
fun PageHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    collapsed: Boolean = false,
    /** The half of the name that is true but not the headline: the year after a month. */
    note: String? = null,
    /** False when the screen draws [LargeTitle] in its own scrolling content. */
    largeTitle: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val y = Yantra.colors
    Column(Modifier.fillMaxWidth().background(y.page)) {
        TopBar(
            onBack = onBack,
            showTitle = collapsed,
            actions = actions,
        ) {
            BarTitle(if (note == null) title else "$title $note")
        }
        if (largeTitle) {
            AnimatedVisibility(
                visible = !collapsed,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                ScreenTitle(title, note = note, modifier = Modifier.fillMaxWidth().padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 14.dp, bottom = 20.dp))
            }
        }
    }
}

/** How long the bar's small title takes to come and go. Quick: it is a label, not an event. */
internal const val BAR_TITLE_FADE_MS = 150

/**
 * The fixed-height row at the top of a screen: back · small title · actions. The small title only
 * ever fades — it is in a slot that is always there, so nothing beside it moves when it appears.
 */

/** How far the back key sits in from the screen's edge, on every screen (R13): TopBar's, and the ink bar's. */
val BAR_INSET = 12.dp

@Composable
fun TopBar(
    onBack: (() -> Unit)?,
    showTitle: Boolean,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    title: @Composable () -> Unit,
) {
    Row(
        // Fixed at a key's press height (48dp). It was as tall as its tallest child, so a word key
        // arriving in the actions — the calendar's Today, on any day but today — grew the bar by
        // the difference over the 38dp back circle and the whole page below dropped and rose with
        // every page turn: the shake.
        modifier.fillMaxWidth().padding(horizontal = BAR_INSET, vertical = 6.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            NavCircle(
                mark = YantraMark.Back,
                contentDescription = "Back",
                onClick = onBack,
                iconSize = 22.dp,
            )
        }
        Box(Modifier.weight(1f)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showTitle,
                enter = fadeIn(tween(BAR_TITLE_FADE_MS)),
                exit = fadeOut(tween(BAR_TITLE_FADE_MS)),
            ) { title() }
        }
        // Before the screen's own actions, so it never displaces them and never moves them by
        // appearing. Every screen that has a header gets it for free, which is the point: the
        // question "is it doing anything" is not about the screen you happen to be on.
        NetworkPulse(Modifier.padding(end = 6.dp))
        actions()
    }
}

/** The screen's name at a size that fits a bar — the same string, not a second title. */
@Composable
fun BarTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = YantraTextStyles.sheetTitle,
        color = Yantra.colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 4.dp),
    )
}

/**
 * The large title as the first thing in a screen's scrolling content. Give it the same
 * [TitleScroll] the bar reads, so the bar knows when it has gone. Horizontal margins are the
 * caller's — it sits inside content that already has them.
 */
@Composable
fun LargeTitle(
    title: String,
    scroll: TitleScroll,
    modifier: Modifier = Modifier,
    note: String? = null,
    bottom: Dp = 20.dp,
) {
    ScreenTitle(
        title,
        note = note,
        modifier = modifier.fillMaxWidth().then(scroll.measure).padding(top = 14.dp, bottom = bottom),
    )
}

/**
 * Whether a screen's large title has scrolled away under its bar — what the bar's small title
 * fades on. Read straight from the scroll position: see [PageHeader] for why that is safe now and
 * was not when the title folded.
 *
 * "Away" is once all but the last [slackPx] of what [measure] is on has gone, which is about where
 * the words themselves have passed under the bar ([LargeTitle] ends in 20dp of air). [measure] must
 * sit at the very top of the title item, since its height is read as a distance from that top.
 */
@Stable
class TitleScroll internal constructor(
    private val slackPx: Float,
    /** How far the title block has scrolled, or null when it is plainly gone (a later item is first). */
    private val scrolled: () -> Float?,
) {
    internal var heightPx by mutableFloatStateOf(0f)

    val measure: Modifier = Modifier.onSizeChanged { heightPx = it.height.toFloat() }

    val past: Boolean by derivedStateOf {
        val s = scrolled()
        when {
            s == null -> true
            heightPx <= 0f -> false
            else -> s >= (heightPx - slackPx).coerceAtLeast(1f)
        }
    }
}

/** A [TitleScroll] for a lazy list whose item [titleIndex] is the [LargeTitle]. */
@Composable
fun rememberTitleScroll(state: LazyListState, titleIndex: Int = 0, slack: Dp = 28.dp): TitleScroll {
    val slackPx = with(LocalDensity.current) { slack.toPx() }
    return remember(state, titleIndex, slackPx) {
        TitleScroll(slackPx) {
            val i = state.firstVisibleItemIndex
            when {
                i < titleIndex -> 0f
                i > titleIndex -> null
                else -> state.firstVisibleItemScrollOffset.toFloat()
            }
        }
    }
}

/** A [TitleScroll] for a `verticalScroll` whose content opens with the [LargeTitle]. */
@Composable
fun rememberTitleScroll(state: ScrollState, slack: Dp = 28.dp): TitleScroll {
    val slackPx = with(LocalDensity.current) { slack.toPx() }
    return remember(state, slackPx) { TitleScroll(slackPx) { state.value.toFloat() } }
}
