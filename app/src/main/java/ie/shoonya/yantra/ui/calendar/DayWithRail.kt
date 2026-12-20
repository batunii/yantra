package ie.shoonya.yantra.ui.calendar

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.Yantra
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.data.db.RailTask
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * How much the day itself gets when the rail is under it.
 *
 * Three quarters left the rail two rows deep, which is a list you scroll rather than one you read.
 * What the rail costs here is *height*, and a timeline can give some: an empty afternoon still looks
 * empty at three fifths of a screen, which is the whole reason to draw one.
 */
const val DAY_SHARE_STACKED = 0.6f

/**
 * And when it is beside the day instead.
 *
 * Left alone at three quarters, because what the rail wants side by side is *width*, and a quarter
 * of a tablet is already more of that than a task title needs. Widening it here would take from the
 * day to buy nothing.
 */
const val DAY_SHARE_WIDE = 0.75f

/** Where page counting starts: far enough from zero that nobody pages to the end. */
private const val PAGE_ORIGIN = 5000

/** What a sitting is worth when a single tap or a drop placed it and nobody said how long. */
val SITTING_LENGTH: Duration = Duration.ofHours(1)

/** Everything on a timeline lands on a quarter hour. A sitting that began at 14:07 is one nobody chose. */
private const val SNAP_MINUTES = 15

private const val MINUTES_IN_DAY = 24 * 60

/** How fast the day scrolls under a drag held at its edge, per frame. */
private const val EDGE_SCROLL_PX = 12f

/**
 * The day, and the tasks waiting for a place in it — CALENDAR_PLAN.md §13A.
 *
 * Timeline and rail, and **which way the screen is cut depends on the screen**. A phone splits top
 * and bottom, so the rail gets the full width and its four shelves fit across it; a tablet splits
 * left and right, where there is width to spare and stacking would waste it. Sliced the other way on
 * a phone, the rail came out about ninety points wide: shelf names clipped at the edge and task
 * titles wrapping to three lines, which is a list you cannot read to choose from.
 *
 * The shares differ with the cut — see [DAY_SHARE_STACKED] and [DAY_SHARE_WIDE].
 *
 * The rail is what a calendar page is otherwise missing: a task with no date cannot be drawn on a
 * calendar at all, which is precisely the task most in need of being given a time.
 *
 * **Arm, then place.** Tapping a task lifts it; the next tap on an hour puts it there. Drag between
 * two independently scrolling surfaces is the accelerator and it is the one gesture here that can
 * pass a test and fail a real finger, so the reliable one is what ships — see CALENDAR_PLAN.md §14.
 *
 * Kept out of `CalendarScreen` so the arming rules are a thing a test can drive rather than a branch
 * buried three composables deep in a screen that needs a database to draw.
 */
@Composable
fun DayWithRail(
    /** The days on screen: one in the day view, three or seven in the multi-day one. */
    span: List<LocalDate>,
    /** Which of them the rail and the headings treat as the current one. */
    day: LocalDate,
    items: List<DayItem>,
    /** Everything in the window, for the multi-day lanes. Ignored when a single day is on screen. */
    days: CalendarDays,
    shelves: Map<RailBucket, List<RailTask>>,
    shelf: RailBucket,
    armed: RailTask?,
    railOpen: Boolean,
    /** Side by side rather than stacked. True where there is width to spare — see the class note. */
    sideBySide: Boolean,
    onShelf: (RailBucket) -> Unit,
    onArm: (RailTask?) -> Unit,
    /** The task itself, reached from the rail without arming it. */
    onOpenTask: (String) -> Unit,
    onOpen: (DayItem) -> Unit,
    /** A tap on a free hour with nothing held up, and which day's hour it was. */
    onNewEvent: (LocalDate, LocalTime) -> Unit,
    /** A range dragged out with nothing held up — §13B asks what goes in it. */
    onMark: (LocalDateTime, LocalDateTime) -> Unit,
    /** Time set aside for a task. No sheet: a sitting has no name to ask for. */
    onSit: (String, LocalDateTime, Duration) -> Unit,
    /** A block now runs from here to here — moved, or stretched from either end. */
    onSpan: (String, LocalDateTime, LocalDateTime) -> Unit,
    onSelectDay: (LocalDate) -> Unit = {},
    /** A pinch on either timeline asking for a different hour height — CALENDAR_PLAN.md §17. */
    onHourHeight: (androidx.compose.ui.unit.Dp) -> Unit = {},
    modifier: Modifier = Modifier,
    /**
     * For the hours alone — the calendar's paging swipe and its slide. The tray of tasks does not
     * depend on the day shown, so it stays still while the days move.
     */
    timelineModifier: Modifier = Modifier,
    /**
     * The view has been paged to the span starting here. Pages are the same width as [span] — a
     * day in Day, a screenful of days in the multi-day view — and the neighbours are drawn as the
     * finger brings them in, from [days].
     */
    onPage: (LocalDate) -> Unit = {},
    /**
     * False until the rail's tasks have been read once. The tray is drawn empty until then — no
     * shelves, no "Nothing due today" — so an empty state is only ever a true one.
     */
    railLoaded: Boolean = true,
) {
    // ---- dragging a task out of the rail and onto an hour ----
    //
    // The two surfaces scroll independently and neither is inside the other, so the drag is carried
    // in root coordinates: the rail row reports where the finger is, the timeline reports where its
    // hour lane is, and the arithmetic that turns one into an hour happens here, between them.
    val scroll = rememberScrollState()
    var lane by remember { mutableStateOf<LaneMetrics?>(null) }
    var dragged by remember { mutableStateOf<RailTask?>(null) }
    var finger by remember { mutableStateOf<Offset?>(null) }

    // The minute under the finger, read rather than remembered.
    //
    // Deliberately a function of the two states rather than a value computed once per composition:
    // the drop handler lives inside a `pointerInput` keyed on the row, so it is the lambda from the
    // *first* composition for the whole life of the gesture. A captured minute would be the minute
    // as it was before the finger moved — which is to say null, every time, for every drag.
    // Reading the states through it is safe because `remember` hands back the same holders.
    fun minuteUnderFinger(): Int? {
        val l = lane?.takeIf { it.coords.isAttached } ?: return null
        val p = finger ?: return null
        // Clipped bounds, so this is the *visible* lane — dragging over the rail's own half of the
        // screen must not silently schedule something on an hour nobody can see.
        if (!l.coords.boundsInRoot().contains(p)) return null
        val top = l.coords.localToRoot(Offset.Zero).y
        // Centred on the finger rather than hung below it, so the hour you are pointing at is the
        // hour that highlights.
        val raw = ((p.y - top) / l.hourPx * 60f).toInt() - SITTING_LENGTH.toMinutes().toInt() / 2
        val snapped = (raw / SNAP_MINUTES) * SNAP_MINUTES
        return snapped.coerceIn(0, MINUTES_IN_DAY - SITTING_LENGTH.toMinutes().toInt())
    }

    /** What the day draws while a task is on its way in. */
    val ghostMinute: Int? = if (dragged == null) null else minuteUnderFinger()

    // Pull toward an edge and the day comes to you. Without this you could only drop on an hour
    // already on screen, which on a phone is about five of them.
    LaunchedEffect(dragged) {
        if (dragged == null) return@LaunchedEffect
        while (true) {
            val l = lane?.takeIf { it.coords.isAttached }
            val p = finger
            if (l != null && p != null) {
                val visible = l.coords.boundsInRoot()
                val edge = l.hourPx * 0.75f
                val by = when {
                    p.y < visible.top + edge && p.y > visible.top - edge -> -EDGE_SCROLL_PX
                    p.y > visible.bottom - edge && p.y < visible.bottom + edge -> EDGE_SCROLL_PX
                    else -> 0f
                }
                if (by != 0f) scroll.scrollBy(by)
            }
            withFrameNanos { }
        }
    }

    // One set of callbacks, two arrangements. The wiring is the feature; which way the screen is cut
    // is a question about the screen, so the two are kept apart rather than the whole thing written
    // out twice with one `Row` changed to a `Column`.
    // A tap on a free hour means the same thing on every day on screen: with a task held up it is
    // where that task goes, and with nothing held it is a new event on *that* day.
    val tapped: (LocalDate, LocalTime) -> Unit = { onDay, at ->
        val held = armed
        if (held != null) onSit(held.nodeId, onDay.atTime(at), SITTING_LENGTH)
        else onNewEvent(onDay, at)
    }
    // A drag with a task held up is that task, exactly that long — the length was the point of
    // dragging rather than tapping. With nothing held, the range is a question.
    val ranged: (LocalDateTime, LocalDateTime) -> Unit = { from, to ->
        val held = armed
        if (held != null) onSit(held.nodeId, from, Duration.between(from, to))
        else onMark(from, to)
    }

    // ---- paging ----
    //
    // The hours are a pager, like Home's two sides: the next day (or the next screenful of days)
    // sits beside this one and comes in under the finger, one to one, and the pager's fling settles
    // it. Pages are counted from an anchor; when the span changes from outside (Today, a tapped
    // date) and does not land on a page boundary, the anchor moves so the current page *is* that
    // span — nothing scrolls, nothing jumps.
    val per = span.size.coerceAtLeast(1)
    var anchor by remember(per) { mutableStateOf(span.first()) }
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = PAGE_ORIGIN) { PAGE_ORIGIN * 2 }
    fun startOf(page: Int): LocalDate = anchor.plusDays(((page - PAGE_ORIGIN) * per).toLong())
    LaunchedEffect(span.first(), per) {
        val want = span.first()
        if (startOf(pager.currentPage) == want) return@LaunchedEffect
        val gap = java.time.temporal.ChronoUnit.DAYS.between(anchor, want)
        if (gap % per == 0L && kotlin.math.abs(gap / per - (pager.currentPage - PAGE_ORIGIN)) <= 1) {
            pager.animateScrollToPage(PAGE_ORIGIN + (gap / per).toInt())
        } else {
            anchor = want.minusDays(((pager.currentPage - PAGE_ORIGIN) * per).toLong())
        }
    }
    // The day on show *now*, not the one this effect started with: it outlives every change of
    // span, and comparing against the first one meant paging back to it ("today → tomorrow →
    // today") looked like no change, so the title stayed on tomorrow over today's hours.
    val shownStart by androidx.compose.runtime.rememberUpdatedState(span.first())
    val pageTo by androidx.compose.runtime.rememberUpdatedState(onPage)
    LaunchedEffect(pager, per) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p ->
            val start = startOf(p)
            if (start != shownStart) pageTo(start)
        }
    }

    val timeline: @Composable (Modifier) -> Unit = { outer ->
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            modifier = outer.then(timelineModifier),
            beyondViewportPageCount = 1,
            key = { it },
        ) { page ->
        val here = page == pager.currentPage
        val first = startOf(page)
        val pageSpan = (0 until per).map { first.plusDays(it.toLong()) }
        val mod = Modifier.fillMaxSize()
        // One scroll per page. The page on screen uses the hoisted one — a drag out of the tray
        // reads it to find the hour under the finger — and the neighbours keep their own, set to
        // the same hour so a day slides in at the height you were looking at. They used to share
        // the hoisted one, and three scrolling columns on one state fought over it: a pinch, which
        // moves the scroll on every event to keep its hour under the fingers, shook.
        // Seeded in an effect, not read here: reading the shared scroll in composition made every
        // page recompose on every pixel of scrolling and every event of a pinch.
        val own = androidx.compose.foundation.rememberScrollState()
        LaunchedEffect(here) { if (!here) own.scrollTo(scroll.value) }
        if (per <= 1) {
            DayTimeline(
                day = first,
                items = days[first].orEmpty(),
                onOpen = onOpen,
                onEmptyTap = { at -> tapped(first, at) },
                onSpan = onSpan,
                onCreateRange = ranged,
                scroll = if (here) scroll else own,
                onLane = { if (here) lane = it },
                ghost = if (!here) null else ghostMinute?.let { it..it + SITTING_LENGTH.toMinutes().toInt() },
                onHourHeight = onHourHeight,
                current = here,
                modifier = mod.padding(horizontal = 8.dp),
            )
        } else {
            // The same lanes, several across. Dragging a task *out of the rail* stays a day-view
            // gesture: with three columns on screen a drop would have to say which day it meant,
            // and the honest answer to that is a second gesture rather than a guess. Arming a task
            // and tapping an hour works here exactly as it does on one day.
            WeekTimeline(
                week = pageSpan,
                days = days,
                selected = day,
                onSelectDay = onSelectDay,
                onOpen = onOpen,
                onEmptyTap = tapped,
                onSpan = onSpan,
                onCreateRange = ranged,
                onHourHeight = onHourHeight,
                modifier = mod.padding(horizontal = 4.dp),
            )
        }
        }
    }
    val rail: @Composable (Modifier) -> Unit = { mod ->
        TaskRail(
            shelves = shelves,
            loaded = railLoaded,
            day = day,
            shelf = shelf,
            // The row being dragged wears the same mark as an armed one: it is the same state —
            // this task, waiting for an hour — arrived at by a different gesture.
            armed = (dragged ?: armed)?.nodeId,
            onShelf = onShelf,
            onArm = onArm,
            onOpen = onOpenTask,
            onDragStart = { dragged = it; finger = null },
            onDragTo = { finger = it },
            onDrop = {
                val task = dragged
                val minute = minuteUnderFinger()
                // Dropped on the day, or dropped nowhere. Nowhere is not a failure — it is how you
                // change your mind halfway, so it leaves no sitting and says nothing.
                if (task != null && minute != null) {
                    onSit(task.nodeId, day.atStartOfDay().plusMinutes(minute.toLong()), SITTING_LENGTH)
                }
                dragged = null
                finger = null
            },
            modifier = mod,
        )
    }

    // The rail is a tray that sits over the foot of the day: a surface of its own, because it is a
    // different thing from the day and you carry tasks out of it. That is what its fill says. It
    // was the same ground as the timeline with a hairline ruled between them.
    val y = Yantra.colors
    // The sheet corner: a tray rising from the edge is a sheet (design-system C21).
    val tray = YantraRadius.sheet

    // The tray slides rather than appearing: how open it is springs from 0 to 1, the day gives up
    // (or takes back) its share as it goes, and the tray itself keeps its full size the whole way
    // — clipped, not squeezed — so it reads as one surface coming up from the edge rather than a
    // list being crushed. Fully open, none of the clipping is there and the layout is the plain
    // weighted one it always was.
    val open by androidx.compose.animation.core.animateFloatAsState(
        if (railOpen) 1f else 0f,
        androidx.compose.animation.core.spring(
            dampingRatio = 1f,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
        ),
        label = "railTray",
    )
    var whole by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val share = 1f - if (sideBySide) DAY_SHARE_WIDE else DAY_SHARE_STACKED
    // Weights must be positive; a hair above zero is the same as none.
    val railWeight = (share * open).coerceAtLeast(0.0001f)
    val showsRail = open > 0.001f

    if (sideBySide) {
        Row(modifier.onSizeChanged { whole = it }) {
            timeline(Modifier.weight(1f - share * open))
            if (showsRail) {
                val trayStyle = Modifier
                    .padding(start = 8.dp)
                    .background(y.cardBg, RoundedCornerShape(topStart = tray, bottomStart = tray))
                    .padding(start = 10.dp, end = 10.dp, top = 14.dp)
                // One wrapper whether moving or still, so the rail is never re-created (and its
                // scroll lost) at the moment the tray comes to rest.
                androidx.compose.foundation.layout.Box(
                    Modifier.weight(railWeight).fillMaxHeight().clipToBounds()
                        .graphicsLayer { alpha = (open * 1.5f).coerceAtMost(1f) },
                ) {
                    rail(
                        if (open >= 1f || whole.width == 0) Modifier.fillMaxSize().then(trayStyle)
                        else Modifier
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .width(with(density) { (whole.width * share).toDp() })
                            .fillMaxHeight()
                            .then(trayStyle),
                    )
                }
            }
        }
    } else {
        Column(modifier.onSizeChanged { whole = it }) {
            timeline(Modifier.weight(1f - share * open))
            if (showsRail) {
                val trayStyle = Modifier
                    .padding(top = 4.dp)
                    .background(y.cardBg, RoundedCornerShape(topStart = tray, topEnd = tray))
                    .padding(start = 10.dp, end = 10.dp, top = 14.dp)
                // One wrapper whether moving or still, so the rail is never re-created (and its
                // scroll lost) at the moment the tray comes to rest.
                androidx.compose.foundation.layout.Box(
                    Modifier.weight(railWeight).fillMaxWidth().clipToBounds()
                        .graphicsLayer { alpha = (open * 1.5f).coerceAtMost(1f) },
                ) {
                    rail(
                        if (open >= 1f || whole.height == 0) Modifier.fillMaxSize().then(trayStyle)
                        else Modifier
                            .wrapContentHeight(Alignment.Top, unbounded = true)
                            .height(with(density) { (whole.height * share).toDp() })
                            .fillMaxWidth()
                            .then(trayStyle),
                    )
                }
            }
        }
    }
}
