package ie.shoonya.yantra.ui.components

import ie.shoonya.yantra.ui.theme.YantraTextStyles
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.togetherWith
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.ui.theme.TABULAR
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.labelText
import ie.shoonya.yantra.ui.theme.label
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.theme.YantraType

/*
 * The page's pieces.
 *
 * Everything a screen in this app is made of, in one file, so that a screen is an arrangement of
 * these and not a fresh drawing. They were lifted out of the week Home, which is where the look was
 * worked out against a real phone until it read as a page: one ground, nothing drawn round or under
 * anything, a few large words against small quiet ones, colour spent on very little. DESIGN.md §2.3
 * is the rule; this is the rule as things you can call.
 *
 * What is here, from the top of a screen down:
 *
 *   ScreenTitle   the one large word a screen has — its name
 *   Heading       a landmark a step down: a day, a week, a group worth a name
 *   SectionHead   a small tracked label over a group
 *   Line          a row: a lead, words, something quiet at the far edge
 *   WordKey       an action that is a word
 *   WordTabs      a choice between a few views, as words
 *   DayCell       a date you can press
 *   Stat          a number worth reading from across the room
 *   Note          a sentence of explanation, in the quiet ink
 *   YantraSheet   a sheet over the page, for a decision that needs room
 *
 * The controls that take a value live beside this file and follow the same rule — [YantraField],
 * [SelectChip], [NeutralChip], [YantraButton], [AddKey], [NavCircle] — and [PageHeader] is the top
 * of any screen that is not Home.
 *
 * A new feature should need nothing that is not in that list. When it seems to, the first question
 * is which of these it really is; a new piece is added here, once, with its reason, and not drawn
 * in place on the screen that wanted it.
 */

/**
 * The one large word on a screen.
 *
 * 32sp at 800 in the display face, pulled tight. It is the screen's name — "Settings", a list's
 * title, the month a calendar is showing — and there is one of it: a second word this size on the
 * same screen stops either of them being the landmark. [note] is what rides beside it on the
 * baseline in the quiet ink, for the half of a name that is true but not the headline: the year
 * after a month, a count after a list.
 */
@Composable
fun ScreenTitle(
    text: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    ink: Color = Yantra.colors.textPrimary,
    maxLines: Int = 2,
) {
    val y = Yantra.colors
    Row(modifier.semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = YantraTextStyles.hero,
            color = ink,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
        )
        if (note != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                note,
                fontSize = YantraType.row,
                fontWeight = FontWeight.W500,
                color = y.textDim,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/**
 * A landmark a step below the screen's name.
 *
 * Two sizes and no others. [large] is 24sp at 800 — Today, a week, a finished session: the place a
 * person is looking for when they open the screen, of which a screen has one or two. Otherwise it
 * is the size of a task, a little heavier, which is enough to head a group when nothing is drawn
 * round the group to compete with it.
 *
 * [highlighted] draws a band of the accent behind the lower half of the word, the way you would run
 * a highlighter over it on paper. It means *now* — today, the thing in progress — and is the only
 * decoration a heading can have.
 *
 * [note] sits at the far edge on the same baseline, small and dim: a date, a count, "3 left".
 */
@Composable
fun Heading(
    text: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    large: Boolean = false,
    highlighted: Boolean = false,
    ink: Color = Yantra.colors.textPrimary,
) {
    val y = Yantra.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = if (large) 40.dp else 32.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Strong enough to read as a mark and not as a tint: the same blue at a third of this
        // disappears on the dark page, and at full strength it is a label and not a highlight.
        // Shared with the highlight a note can carry (InlineMarks), which is this band on any words.
        val mark = if (highlighted) highlighterInk(y) else Color.Transparent
        // The highlighter is drawn through the word once, left to right, the first time the word
        // is marked — and then it is simply there. Saveable, so a lazy list scrolling Today off
        // and back keeps it drawn rather than swiping it again on every return. Read in the draw
        // phase only: the stroke moves without recomposing or relaying out anything.
        var stroked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val sweep = remember { androidx.compose.animation.core.Animatable(if (stroked) 1f else 0f) }
        LaunchedEffect(highlighted) {
            if (!highlighted) { sweep.snapTo(0f); stroked = false; return@LaunchedEffect }
            if (stroked) { sweep.snapTo(1f); return@LaunchedEffect }
            kotlinx.coroutines.delay(60)
            sweep.animateTo(1f, tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            stroked = true
        }
        // The title takes all the width the note leaves, and is only cut when it truly runs out.
        // It used to share that width with a spacer, each weighted 1, so it got half of what was
        // free — "Yesterday" became "Yester…" beside a short date with room to spare.
        Box(Modifier.weight(1f).alignByBaseline()) {
        Text(
            text,
            style = if (large) YantraTextStyles.screen else YantraTextStyles.card,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .drawBehind {
                    if (!highlighted) return@drawBehind
                    val reach = sweep.value
                    if (reach <= 0f) return@drawBehind
                    drawRoundRect(
                        color = mark,
                        topLeft = Offset(-HighlighterBand.lead.toPx(), size.height * HighlighterBand.TOP),
                        size = Size((size.width + HighlighterBand.extra.toPx()) * reach, size.height * HighlighterBand.HEIGHT),
                        cornerRadius = CornerRadius(HighlighterBand.corner.toPx()),
                    )
                },
        )
        }
        if (note != null) {
            Text(
                note,
                fontSize = YantraType.meta,
                fontWeight = FontWeight.W500,
                color = y.textDim,
                maxLines = 1,
                modifier = Modifier.padding(start = 12.dp).alignByBaseline(),
            )
        }
    }
}

/**
 * The label over a group, with the room a group gets.
 *
 * [SectionLabel] is the words; this is the words and the space, so that the distance between one
 * group and the next is the same on every screen without each screen choosing it. The space above
 * is what separates two groups — nothing is drawn between them — which is why it is a generous one.
 */
@Composable
fun SectionHead(
    text: String,
    modifier: Modifier = Modifier,
    ink: Color = Yantra.colors.textMuted,
    /** False for the first group under a title, which the title's own space already sets apart. */
    spaced: Boolean = true,
) {
    SectionLabel(
        text,
        modifier = modifier.padding(top = if (spaced) YantraSpace.group else YantraSpace.s, bottom = YantraSpace.s),
        color = ink,
    )
}

/**
 * A sentence of explanation, in the quiet ink.
 *
 * For the line under a label that says what the group is for, or under a control that needs one.
 * If a screen needs more than a sentence here, the screen is the thing to change.
 */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        fontSize = YantraType.meta,
        lineHeight = 18.sp,
        color = Yantra.colors.textMuted,
    )
}

/**
 * A row.
 *
 * The thing nearly every screen is a list of: a setting, a list on Home, an event on a day, a
 * search result, a person, an archived task. It is words on the page and nothing else — no card,
 * no outline, no rule beneath — and what separates one from the next is that each is 48dp tall.
 *
 *   [lead]      what comes before the words, in a column [leadWidth] wide so the words of every row
 *               start at the same place: a glyph, an icon, an hour
 *   [title]     the words. One weight heavier with [strong], for a row that is a destination
 *   [note]      a second line under them, small and muted
 *   [meta]      where or when or how many, at the far edge, small and dim
 *   [trailing]  a control that belongs to this row: a switch, a key
 *
 * The press covers the row from edge to edge of the screen, and [inset] is how far the content
 * sits in from those edges — the page margin, unless the row is inside something already inset.
 * A row with no [onClick] has no ripple and no role: a row that looks pressable and is not is a
 * small lie that makes a whole screen feel broken.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Line(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    note: String? = null,
    meta: String? = null,
    strong: Boolean = false,
    /** Finished: struck through and dimmed. */
    struck: Boolean = false,
    /** Not the point of the screen: muted, without being finished. */
    quiet: Boolean = false,
    ink: Color? = null,
    inset: Dp = PAGE_MARGIN,
    leadWidth: Dp = LEAD_WIDTH,
    titleLines: Int = 1,
    /** The node this line opens, when it opens a page: its name then travels there — see sharedTitle. */
    opens: String? = null,
    lead: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val y = Yantra.colors
    Row(
        modifier
            .fillMaxWidth()
            .then(
                when {
                    onClick != null && onLongClick != null ->
                        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    onClick != null -> Modifier.clickable(onClick = onClick)
                    else -> Modifier
                }
            )
            .heightIn(min = if (note == null) LINE_HEIGHT else TALL_LINE_HEIGHT)
            .padding(horizontal = inset, vertical = if (note == null) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) {
            Box(Modifier.width(leadWidth), contentAlignment = Alignment.CenterStart) { lead() }
        }
        Column(Modifier.weight(1f)) {
            // A finished line is struck with the task row's pen (TitleStrike), never the font's
            // ruler line: one strike everywhere a finished thing is shown.
            val strike by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (struck) 1f else 0f,
                animationSpec = androidx.compose.animation.core.tween(if (struck) INK_STRIKE_MS else 160),
                label = "lineStrike",
            )
            var titleLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            Box {
                Text(
                    title,
                    fontSize = YantraType.row,
                    fontWeight = if (strong) FontWeight.W600 else FontWeight.W500,
                    color = ink ?: when {
                        struck -> y.textDim
                        quiet -> y.textMuted
                        else -> y.textPrimary
                    },
                    maxLines = titleLines,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { titleLayout = it },
                    modifier = Modifier.sharedTitle(titleKey(opens.orEmpty()), enabled = opens != null, text = title.takeIf { opens != null }),
                )
                TitleStrike(opens ?: title, titleLayout, strike)
            }
            if (note != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    note,
                    fontSize = YantraType.meta,
                    color = y.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (meta != null) {
            Text(
                meta,
                fontSize = YantraType.meta,
                fontWeight = FontWeight.W500,
                style = LocalTextStyle.current.copy(fontFeatureSettings = TABULAR),
                color = y.textDim,
                maxLines = 1,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** As tall as a thing you press has to be, and no taller: a row is words, not a slab. */
val LINE_HEIGHT = 48.dp

/** A row with a second line under its words. */
val TALL_LINE_HEIGHT = 56.dp

/** The column a row's lead sits in, so every row's words start at the same place. */
val LEAD_WIDTH = 36.dp

/**
 * **The way back to today** (R19): the one accent [WordKey], "Today" on its `accentFill` ground.
 * Drawn only when there is somewhere to come back from; the Week and the calendar both use it.
 */
@Composable
fun TodayKey(onClick: () -> Unit, modifier: Modifier = Modifier) =
    WordKey("Today", onClick = onClick, modifier = modifier, ink = Yantra.colors.accentText, ground = Yantra.colors.accentFill)

/**
 * An action that is a word.
 *
 * For the thing you can do on a screen that is not *the* thing you do there: Today, Someday, Edit,
 * Done. The press is 48dp; the word, and the ground under it when it has one, is smaller, so two of
 * them side by side do not read as a row of buttons.
 *
 * [ground] is the fill behind the word. It defaults to none — the word alone is the key — and takes
 * a fill when the key is *on* or when it has to be found against a busy part of the page.
 * [count] rides after the word, a weight heavier.
 */
@Composable
fun WordKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ink: Color = Yantra.colors.textSecondary,
    ground: Color = Color.Transparent,
    count: Int? = null,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(YantraRadius.pill))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            buildAnnotatedString {
                append(label)
                if (count != null) {
                    append("  ")
                    withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(count.toString()) }
                }
            },
            fontSize = YantraType.label,
            fontWeight = FontWeight.W600,
            color = ink,
            maxLines = 1,
            modifier = Modifier
                .background(ground, RoundedCornerShape(YantraRadius.pill))
                .heightIn(min = 36.dp)
                .padding(horizontal = 12.dp)
                .wrapContentHeight(Alignment.CenterVertically),
        )
    }
}

/**
 * A choice between a few views of the same thing, as words.
 *
 * Week and Lists on Home; Month, 3 days and Day on the calendar. The one you are on is in the full
 * ink and a weight heavier; the others are dim. No track, no pill, no underline: a segmented
 * control is a box with boxes in it, and the difference between a word you are on and a word you
 * are not is something type can say by itself.
 *
 * Not for more than four, and not for actions — a word here is a place, and pressing it changes
 * what the screen shows and nothing else.
 */
@Composable
fun WordTabs(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    // Words on the page and nothing behind them. The chosen one is in full ink and heavier; that is
    // the whole of the signal (a travelling dot was tried, and the weight already said it).
    // A track with a pill in it was tried and was the loudest thing on the screen: five filled
    // shapes in one bar. Here the add key is the only filled thing in the row, which is the point.
    Box(modifier.height(TRACK)) {
        Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { i, word ->
                val on = i == selected
                val ink by androidx.compose.animation.animateColorAsState(
                    if (on) y.textPrimary else y.textDim,
                    animationSpec = androidx.compose.animation.core.tween(ARRIVE_MS),
                    label = "tabInk",
                )
                // The word you move to settles into place — a breath up and back, once — so the
                // change of weight reads as arriving rather than as a font swap.
                val settle = rememberPulse(on, peak = 1.07f)
                Box(
                    Modifier
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(YantraRadius.key))
                        .clickable { onSelect(i) }
                        .semantics { role = Role.Tab; this.selected = on }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        word,
                        fontFamily = YantraDisplay,
                        fontSize = YantraType.card,
                        fontWeight = if (on) FontWeight.W700 else FontWeight.W500,
                        color = ink,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer { scaleX = settle.value; scaleY = settle.value },
                    )
                }
            }
        }
    }
}

/**
 * A date you can press.
 *
 * One cell of Home's week strip and of the calendar's month, the same on both: a number, in a disc
 * when the day is something. There are three things a day can be, and each has one look —
 *
 *   today      the accent, solid, with the number knocked out of it
 *   [chosen]   the day the screen is showing: the faint neutral disc
 *   [landing]  the day a dragged task would drop on: the accent's wash
 *
 * — and one thing it can have, [marked]: a dot under the number, for a day with something on it.
 * The dot says only that; how much is on a day is what opening it is for.
 *
 * [letter] is the weekday's initial over the number. A strip has it on every cell; a month has it
 * once, over the columns, and passes null here.
 */
@Composable
fun DayCell(
    number: Int,
    spoken: String,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    letter: String? = null,
    /** Past, or outside the month being shown. */
    faded: Boolean = false,
    chosen: Boolean = false,
    landing: Boolean = false,
    marked: Boolean = false,
    enabled: Boolean = true,
    minHeight: Dp = if (letter != null) 60.dp else 48.dp,
) {
    val y = Yantra.colors
    Column(
        modifier
            .heightIn(min = minHeight)
            .alpha(if (enabled) 1f else ie.shoonya.yantra.ui.theme.DISABLED_ALPHA)
            .clip(RoundedCornerShape(YantraRadius.panel))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = spoken +
                    (if (isToday) ", today" else "") + (if (marked) ", has things on it" else "")
                selected = chosen
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (letter != null) {
            Text(
                letter,
                fontSize = YantraType.caption,
                fontWeight = FontWeight.W600,
                color = if (isToday) y.accentText else y.textDim,
            )
            Spacer(Modifier.height(5.dp))
        }
        // The disc fades between states rather than switching, and a day you pick takes its disc
        // with a small give — the strip answering the thumb. Both read in the draw phase.
        val disc = androidx.compose.animation.animateColorAsState(
            when {
                landing -> y.accentFill
                isToday -> y.accent
                chosen -> y.neutralChipBg
                else -> Color.Transparent
            },
            animationSpec = tween(ARRIVE_MS),
            label = "dayDisc",
        )
        val give = rememberPulse(chosen && !isToday, peak = 1.1f)
        Box(
            Modifier
                .sizeIn(minWidth = 36.dp, minHeight = 32.dp)
                .graphicsLayer { scaleX = give.value; scaleY = give.value }
                .drawBehind {
                    drawRoundRect(disc.value, cornerRadius = CornerRadius(size.minDimension / 2f))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                number.toString(),
                fontSize = YantraType.row,
                fontWeight = if (isToday) FontWeight.W700 else FontWeight.W600,
                style = LocalTextStyle.current.copy(fontFeatureSettings = TABULAR),
                color = when {
                    landing -> y.accentText
                    isToday -> y.onAccent
                    faded -> y.textDim
                    else -> y.textPrimary
                },
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.size(4.dp).background(if (marked) y.textDim else Color.Transparent, CircleShape))
    }
}

/**
 * A number worth reading from across the room.
 *
 * The figure at the size of a landmark, and under it, small, what it is a count of. For the two or
 * three numbers a screen exists to show — time focused this week, tasks finished — and not for
 * every number on it: a figure that is merely true belongs at the end of a [Line].
 */
@Composable
fun Stat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    ink: Color = Yantra.colors.textPrimary,
) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(
            value,
            style = YantraTextStyles.screen,
            color = ink,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = YantraType.meta,
            fontWeight = FontWeight.W500,
            color = Yantra.colors.textMuted,
            maxLines = 1,
        )
    }
}

/**
 * A sheet over the page.
 *
 * For a decision that needs more room than a row has and less than a screen: a date, a person, an
 * event's details. It is one of the few surfaces with a fill of its own, because it floats — and it
 * is the *same* surface every time: one colour, one corner, one handle, its name in one size at one
 * place. Eight sheets had been built one at a time and no two of them agreed on those.
 *
 * [title] is optional because some sheets are a single control that names itself; [action] rides at
 * the far end of the title's line (a refresh, a word key). The content is inset the page margin and
 * spaced [spacing] apart; a child that has to run edge to edge can pass [inset] = 0 and inset the
 * rest itself. The title always keeps the margin.
 *
 * The content rises into place a beat after the sheet arrives, so the sheet reads as one movement
 * that settles rather than a slab that slams in. It is lifted clear of the keyboard and the
 * navigation bar. [scrollable] scrolls the content between a title and a [footer] that stay put,
 * for a sheet that can outgrow a short phone; leave it off for one that holds its own lazy list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YantraSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    /** Half height first, for a sheet that is a long list. Most are not. */
    partial: Boolean = false,
    inset: Dp = PAGE_MARGIN,
    spacing: Dp = YantraSpace.m,
    scrollable: Boolean = false,
    action: (@Composable RowScope.() -> Unit)? = null,
    /**
     * What stays put under scrolling content: the row that ends the job. A sheet that grew a row at
     * a time once pushed its Save off the bottom of the screen, with nothing to say so.
     */
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val y = Yantra.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = !partial),
        containerColor = y.cardBg,
        contentColor = y.textPrimary,
        shape = RoundedCornerShape(topStart = YantraRadius.sheet, topEnd = YantraRadius.sheet),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(y.tileBorder, CircleShape),
            )
        },
        modifier = modifier,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = YantraSpace.l),
        ) {
            if (title != null || action != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .padding(horizontal = PAGE_MARGIN)
                        .padding(top = YantraSpace.xs, bottom = YantraSpace.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (title != null) SheetTitle(title, Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    if (action != null) action()
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = inset)
                    .risesIn(),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = content,
            )
            if (footer != null) {
                Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_MARGIN), content = footer)
            }
        }
    }
}


/**
 * How a row comes and goes.
 *
 * A row that is added fades in over a fifth of a second; one that is removed fades out faster,
 * because the eye has already moved on; the rows around either slide to their new places on a soft
 * spring rather than jumping. That last is most of it: finishing a task, writing one, or opening a
 * day used to rearrange the page in one frame, and a page that rearranges itself in one frame reads
 * as a page that was replaced. The system's animation scale still applies, so "remove animations"
 * in Android's settings makes all of this instant.
 */
fun LazyItemScope.arrives(fadeIn: Boolean = true): Modifier = Modifier.animateItem(
    fadeInSpec = if (fadeIn) tween(ARRIVE_MS) else null,
    placementSpec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold),
    fadeOutSpec = tween(LEAVE_MS),
)

/**
 * False until a list has drawn its first real contents, then true for good.
 *
 * For [arrives]: a screen opening on its data is not every row arriving at once. Without this the
 * whole page faded in row by row on every open, while it was also scrolling to today — work for the
 * first frames that matter most, spent on an animation that said nothing.
 */
@Composable
fun rememberSettled(loaded: Boolean): Boolean {
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (loaded && !settled) {
            // Two frames: the first lays the rows out, the second is the first one a change could
            // be seen against.
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            settled = true
        }
    }
    return settled
}

/**
 * A one-shot give: when [trigger] turns true — not on first draw — the value rises to [peak] and
 * springs back to 1, in about a quarter of a second. For scale in a graphicsLayer, so the beat costs
 * no recomposition. Nothing repeats; the system's animation scale applies.
 */
@Composable
fun rememberPulse(trigger: Boolean, peak: Float = 1.06f): androidx.compose.runtime.State<Float> {
    val v = remember { androidx.compose.animation.core.Animatable(1f) }
    val seen = remember { booleanArrayOf(false) }
    LaunchedEffect(trigger) {
        val first = !seen[0]
        seen[0] = true
        if (first || !trigger) { v.snapTo(1f); return@LaunchedEffect }
        v.animateTo(peak, tween(80, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        v.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
    }
    return v.asState()
}

/**
 * Rises into place: a short fade and a few dp of travel, once, when first composed — or again when
 * [key] changes. For the sentence on an empty screen, so "nothing here" arrives rather than blinks.
 */
@Composable
fun Modifier.risesIn(key: Any? = Unit): Modifier {
    val p = remember(key) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(key) {
        p.animateTo(1f, tween(220, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * 6.dp.toPx()
    }
}

/**
 * Something carried under the finger: a row picked up and dragged. The raised card colour and a soft
 * shadow — nothing outlined (design-system C11). Lifting is height, not a border; the one ring the
 * system allows is the chosen one.
 */
@Composable
fun Modifier.carried(radius: androidx.compose.ui.unit.Dp = ie.shoonya.yantra.ui.theme.YantraRadius.surface): Modifier {
    val y = ie.shoonya.yantra.ui.theme.Yantra.colors
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(12.dp, shape, clip = false)
        .clip(shape)
        .background(y.cardBg)
}

/**
 * A row's press: click and long-press, with the row giving a little under the thumb (0.98) and
 * springing back — the same answer [AddKey] gives, at a row's scale. The press shows only once the
 * gesture is a tap, so a scroll does not shrink the rows it starts on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
): Modifier {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val scale = androidx.compose.animation.core.animateFloatAsState(
        if (down) 0.98f else 1f,
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "rowPress",
    )
    return this
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .combinedClickable(
            interactionSource = press,
            indication = androidx.compose.foundation.LocalIndication.current,
            onClickLabel = onClickLabel,
            onClick = onClick,
            onLongClick = onLongClick,
        )
}

/** Long enough to be seen arriving, short enough never to be waited for. */
const val ARRIVE_MS = 180

/** Leaving is quicker than arriving: nobody watches a thing go. */
const val LEAVE_MS = 120

/** The height of every key in a bottom bar: the tab track and the round keys beside it. */
val TRACK = 48.dp

/**
 * The side margin of a bottom bar — narrower than the page's, because the bar is keys, not text,
 * and three words plus two keys have to fit across a 360dp phone.
 */
val BAR_MARGIN = 14.dp

/**
 * A key in a bottom bar: a bare mark, the height of the tabs beside it.
 * [on] turns it the accent, for a key that is a switch (the calendar's task rail).
 */
@Composable
fun BarKey(
    mark: ie.shoonya.yantra.ui.components.YantraMark,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
) {
    val y = Yantra.colors
    // A bare mark: no disc behind it. The press shows as a round ripple, and a switch that is on
    // says so in the accent — the colour, not a filled shape, carries it.
    val tint by androidx.compose.animation.animateColorAsState(
        if (on) y.accent else y.textMuted,
        animationSpec = androidx.compose.animation.core.tween(ARRIVE_MS),
        label = "barKey",
    )
    // An IconKey at the key size (Large, 24): it was 23dp, off the three sizes.
    IconKey(mark, contentDescription, onClick = onClick, modifier = modifier, target = TRACK, markSize = YantraIcons.Large, tint = tint, on = on)
}


/**
 * **Where a task lives**, said the same way on every screen: the repository's dot, then the list's
 * name in the quiet ink.
 *
 * The dot is the only colour, and it is the repository's — one hue per repository, learned on the
 * Lists side under each repository's heading. It is there only when more than one is open (with one,
 * a mark that always means the same thing means nothing), so [workspace] is null then. The name is
 * never coloured: the week page wrote it grey after a dot, the smart lists wrote it in the list's
 * own colour beside a stripe in the repository's, and the player wrote it in capitals — three ways
 * to say one fact.
 */
@Composable
fun WhereMark(list: String, workspace: Color?, modifier: Modifier = Modifier, dim: Boolean = false) {
    val y = Yantra.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (workspace != null) {
            WorkspaceDot(workspace)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            list,
            fontSize = YantraType.meta,
            fontWeight = if (workspace != null) FontWeight.W600 else FontWeight.W500,
            color = whereInk(workspace, if (dim) y.textDim else y.textMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A workspace, as a mark: a plain solid dot of its colour.
 *
 * Plain on purpose. A halo round it read as a status light — live, recording, busy — and a square
 * broke the app's one shape rule. What makes the dot legible is the name beside it wearing the same
 * colour ([whereInk]), not decoration on the dot. Worn wherever a task says where it lives, and on
 * the Lists side beside the workspace's name, where the colour is learned.
 */
@Composable
fun WorkspaceDot(colour: Color, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 9.dp) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        drawCircle(colour, radius = this.size.minDimension * 0.4f)
    }
}

/**
 * The list's name in its workspace's colour, with the same text recipe a label chip uses
 * ([ie.shoonya.yantra.ui.theme.labelText]) — one colour wears one text tint everywhere. The name and the dot then say one thing — "this list, in that
 * workspace" — rather than a coloured speck beside a grey word that could belong to anything.
 */
@Composable
fun whereInk(workspace: Color?, quiet: Color): Color =
    if (workspace == null) quiet else Yantra.colors.labelText(workspace)

/** [WhereMark] inside a line of text: the same dot, as a glyph, and the same quiet name. */
fun androidx.compose.ui.text.AnnotatedString.Builder.appendWhere(list: String, workspace: Color?, ink: Color, colors: ie.shoonya.yantra.ui.theme.YantraColors) {
    if (workspace != null) {
        // The same mark as [WorkspaceDot], drawn as a placeholder; the caller's Text must pass
        // [WHERE_INLINE] as inlineContent, which [whereInline] builds.
        appendInlineContent(WHERE_DOT_ID, "\u25CF")
        append("\u2009")
        withStyle(
            androidx.compose.ui.text.SpanStyle(
                color = colors.labelText(workspace),
                fontWeight = FontWeight.W600,
            )
        ) { append(list) }
    } else {
        withStyle(androidx.compose.ui.text.SpanStyle(color = ink)) { append(list) }
    }
}

const val WHERE_DOT_ID = "where-dot"

/** What a Text holding [appendWhere] passes as `inlineContent`, for the dot in [workspace]'s colour. */
fun whereInline(workspace: Color?): Map<String, androidx.compose.foundation.text.InlineTextContent> =
    if (workspace == null) emptyMap() else mapOf(
        WHERE_DOT_ID to androidx.compose.foundation.text.InlineTextContent(
            androidx.compose.ui.text.Placeholder(
                width = 9.sp,
                height = 9.sp,
                placeholderVerticalAlign = androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter,
            )
        ) { WorkspaceDot(workspace, Modifier.fillMaxSize(), size = 9.dp) }
    )
