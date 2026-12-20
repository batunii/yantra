package ie.shoonya.yantra.ui.calendar

import ie.shoonya.yantra.ui.components.partsUnder
import ie.shoonya.yantra.ui.components.TodayKey
import ie.shoonya.yantra.ui.format.Clock
import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import ie.shoonya.yantra.ui.components.risesIn
import ie.shoonya.yantra.ui.components.arrives
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ie.shoonya.yantra.ui.components.LEAVE_MS
import ie.shoonya.yantra.ui.components.ARRIVE_MS
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.BAR_MARGIN
import ie.shoonya.yantra.ui.components.DayCell
import ie.shoonya.yantra.ui.components.Heading
import ie.shoonya.yantra.ui.components.Line
import ie.shoonya.yantra.ui.components.Note
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.WordTabs
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange

/**
 * Short, and one line.
 *
 * The full month name wrapped to three lines once the M/W/D switcher joined the bar — a phone is
 * only so wide, and the heading is the part that can give without anything being lost.
 */

/**
 * What is on screen, said out loud.
 *
 * The month name alone was fine while a month was all there was; in the day view it left nothing on
 * screen saying *which* day you were looking at, which is the one thing a day view has to answer.
 */
internal fun heading(
    mode: CalendarMode,
    month: java.time.YearMonth,
    selected: LocalDate,
    days: Int,
    locale: java.util.Locale,
): Pair<String, String?> = when (mode) {
    // The month is the screen's large word, and the year rides beside it: you know the year.
    CalendarMode.MONTH -> month.month.getDisplayName(TextStyle.FULL, locale) to month.year.toString()
    // Named the way Home names a day — Today, Tomorrow, Saturday — with its date after it.
    CalendarMode.DAY -> Dates.dayName(selected, LocalDate.now(), locale) to Dates.withWeekday(selected, locale)
    CalendarMode.WEEK -> {
        // Dates.weekSpan names both months across a month's end: "28 Dec – 3 Jan", not "28 – 3 Jan".
        Dates.weekSpan(TimelineLayout.span(selected, days), locale) to null
    }
}


/**
 * How wide the calendar gets before it stops growing.
 *
 * A month is a fixed amount of information and a seven-column grid stretched across a tablet gives
 * cells the size of playing cards. Capping the whole column — header, grid and day list together —
 * rather than the grid alone is what keeps them in one line of sight: an earlier version centred the
 * grid and left everything else against the left margin, which read as two unrelated screens.
 *
 * 48dp a cell is the metric `DueSheet`'s picker already uses, so the two read as the same calendar.
 */
private val CONTENT_MAX_WIDTH = 460.dp

/** Where a screen stops being a phone. The usual breakpoint, and where seven columns start to fit. */
private val TABLET_WIDTH = 600.dp

/**
 * Where the month stops being one column and becomes two.
 *
 * Higher than [TABLET_WIDTH] on purpose, and the arithmetic is the whole argument: the panes split
 * the width evenly, so side-by-side at 600dp would give the grid 300dp — cells barely wider than
 * the numerals in them — and the day list the same 300dp, which is narrower than the phone it was
 * designed for. Two cramped panes are worse than one good column. At 720dp both are real.
 */
private val MONTH_TWO_PANE = 720.dp
private val CELL_HEIGHT = 52.dp

/**
 * The month, and what is on the day you tapped — CALENDAR_PLAN.md §6.
 *
 * Events and due tasks share one list, because they answer the same question and interleaving two
 * lists in the view is how the two end up sorted differently. The bucketing that decides which day
 * a thing lands on is [CalendarBucketer], kept out of here so the off-by-ones can be tested.
 */
@Composable
fun CalendarScreen(
    nav: NavHostController,
    /**
     * A day to land on, as an ISO date — how the calendar widget points at one.
     *
     * Applied once, keyed by the string: the screen is re-composed for every state it has, and a
     * selection re-applied on each of those would make the grid un-tappable from the outside in.
     */
    startOn: String? = null,
) {
    val vm: CalendarViewModel = viewModel { CalendarViewModel(container()) }
    LaunchedEffect(startOn) {
        startOn?.let { iso -> runCatching { LocalDate.parse(iso) }.getOrNull()?.let(vm::select) }
    }
    val month by vm.month.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val days by vm.days.collectAsStateWithLifecycle()
    // Null until the days are read: the day pane says nothing until it knows. Read straight from
    // the map on the day selected, not through a second flow, so a tapped day and its rows change
    // in the same frame — the pane fades through on a new day, and a lag would have it fade in on
    // the old day's rows first.
    val daysRead by vm.daysRead.collectAsStateWithLifecycle()
    val allItems = daysRead?.let { it[selected].orEmpty() }
    // A task with time set aside for it today is listed once, as that time: the day pane showed
    // "20:30 things don't stay in place, until 21:30" and then "due things don't stay in place".
    val items = remember(allItems) { withoutSatTasks(allItems.orEmpty()) }
    val itemsLoaded = allItems != null
    val itemsSettled = ie.shoonya.yantra.ui.components.rememberSettled(itemsLoaded)
    val mode by vm.mode.collectAsStateWithLifecycle()
    val y = Yantra.colors

    // Seven days need room; a phone has not got it. Measured from the window rather than from
    // Configuration.screenWidthDp, which lint asks us not to read in a composable.
    val widthDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val daysAcross = if (widthDp >= TABLET_WIDTH) 7 else 3
    LaunchedEffect(daysAcross) { vm.setDaysOnScreen(daysAcross) }

    // null = closed. Editing carries the event it opened on; creating carries nothing.
    var sheet by remember { mutableStateOf<EventSheetTarget?>(null) }
    // A range marked on an empty day, waiting to be told what goes in it — CALENDAR_PLAN.md §13B.
    var marked by remember { mutableStateOf<ClosedRange<java.time.LocalDateTime>?>(null) }
    val scope = rememberCoroutineScope()

    val railLoad by vm.railReady.collectAsStateWithLifecycle()
    val rail = railLoad.orEmpty()
    val shelf by vm.shelf.collectAsStateWithLifecycle()
    val armed by vm.armed.collectAsStateWithLifecycle()
    // Open, on every screen. The rail is what the day view is *for* — a calendar can only draw what
    // already has a date, so the task most in need of a time is the one it cannot show, and a rail
    // you have to go and find does not answer that. An earlier version opened it only on a tablet,
    // which meant the phone showed the same day it always had.
    //
    // The toggle stays, because the full-width day is the right shape for reading a busy one and
    // for the mark-then-pick gesture — see §13B.
    var railOpen by remember { mutableStateOf(true) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // How tall an hour is — CALENDAR_PLAN.md §17. Read once from this device's preferences and
    // written back as it changes, because re-pinching on every visit would be worse than no zoom.
    var hourHeight by remember { mutableStateOf(loadHourHeight(context)) }
    // Saved once the pinch rests, not on each of the dozens of events in one: every save queued a
    // write to disk.
    LaunchedEffect(hourHeight) {
        kotlinx.coroutines.delay(400)
        saveHourHeight(context, hourHeight)
    }

    // A permission granted in Settings, or a calendar ticked there, cannot reach this screen as a
    // Flow. Asking again on resume is the cheap and correct answer: it is one provider query.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.overlayChanged()
        onPauseOrDispose { }
    }

    // Whether today is already on screen, which is the only thing that makes a Today key worth
    // drawing — CALENDAR_UI.md §1.
    val showsToday = remember(mode, month, selected, daysAcross) {
        val today = LocalDate.now()
        when (mode) {
            CalendarMode.MONTH -> YearMonth.from(today) == month
            CalendarMode.DAY -> today == selected
            CalendarMode.WEEK -> TimelineLayout.span(selected, daysAcross).contains(today)
        }
    }

    // Each task's row line for the rail, from the shared feed — looked up, never queried, per row.
    val rowMeta by vm.weekMeta.collectAsStateWithLifecycle()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalHourHeight provides hourHeight,
        ie.shoonya.yantra.ui.components.LocalRowMeta provides rowMeta,
    ) {
    Column(
        Modifier
            .fillMaxSize()
            .background(y.page)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Two panes rather than one narrow column — see [MONTH_TWO_PANE].
        val twoPaneMonth = mode == CalendarMode.MONTH && widthDp >= MONTH_TWO_PANE

        Column(
            Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                // A month is a fixed amount of information and stretching it gives cells the size
                // of playing cards. A timeline is not: an hour with three things in it wants every
                // pixel there is, and the rail beside it wants a quarter of a real width rather
                // than a quarter of 460dp.
                //
                // Two panes are not capped either: the cap is on the **grid**, and the day list
                // beside it should have whatever is left.
                .widthIn(
                    max = if (mode == CalendarMode.MONTH && !twoPaneMonth) CONTENT_MAX_WIDTH
                    else Dp.Unspecified
                )
                // Weighted, so the bar below it gets a height at all. Without this the content
                // takes every remaining pixel — the timeline inside asks for weight(1f) and there
                // was nothing above it competing — and the bar is laid out past the bottom edge,
                // which looks exactly like a bar that was never added.
                .weight(1f),
        ) {
        // The screen was named twice — CALENDAR_UI.md §1.
        //
        // PageHeader carried "Calendar", the mode switch and the `+`; MonthBar underneath carried
        // the month, a Tasks toggle, a Today key and two chevrons. That is the screen named twice
        // and five controls in a band DESIGN.md §6 reserves for things you only read.
        //
        // The `+` was the worst of them. Its own comment justified it as sitting "in space the
        // title bar already had spare", which is exactly the reasoning §6 forbids — the primary
        // action of the screen parked in the one corner a thumb cannot reach, at a 34dp target
        // under the 48dp minimum. It is a proper key in the bottom bar now, the same object as
        // Home's.
        //
        // Inside the capped column, not above it. Left outside, the title sat hard against the
        // left margin while the month it names floated in the middle of a tablet — the screen
        // named in one place and drawn in another, which reads as two unrelated screens.
        // The header says what is on screen, not what the screen is called. "Calendar" over a
        // smaller "Dec 2026" was two headings, and the one you needed was the small one. A month
        // gets the full large title; the day views fold it into the top row, the way every header
        // here folds when the room is wanted for what is under it — and an hour grid wants it.
        val locale = LocalConfiguration.current.locales[0]
        val (title, titleNote) = heading(mode, month, selected, daysAcross, locale)
        PageHeader(
            title = title,
            note = titleNote,
            onBack = { nav.popBackStack() },
            collapsed = mode != CalendarMode.MONTH,
        ) {
            // The same key, in the same place, as Home's: there when you are somewhere else.
            // It comes and goes with a fade rather than in a frame, as you page away from today and back.
            androidx.compose.animation.AnimatedVisibility(
                visible = !showsToday,
                enter = ie.shoonya.yantra.ui.components.appearIn + androidx.compose.animation.expandHorizontally(expandFrom = Alignment.End),
                exit = ie.shoonya.yantra.ui.components.appearOut + androidx.compose.animation.shrinkHorizontally(shrinkTowards = Alignment.End),
            ) {
                Row {
                    TodayKey(onClick = { vm.today() })
                    Spacer(Modifier.width(4.dp))
                }
            }
        }

        // Swipe to page — CALENDAR_UI.md §1.
        //
        // This is what replaced the two chevrons, and it has to exist before they can go: a band
        // with no way forward is not a simplification. It steps by whatever the view is a view
        // *of*, which is the rule `step` already keeps — a month in Month, a screenful in Week, a
        // day in Day.
        //
        // `awaitEachGesture` with a threshold rather than `detectHorizontalDragGestures`, because
        // the timeline underneath owns vertical drags for blocks and pinch for the hour height.
        // Claiming the gesture only once it is clearly sideways leaves those alone.
        //
        // The page follows the finger one to one once the drag is plainly sideways. Let go past a
        // quarter of the width, or flicked, and it carries on off the edge the way it was thrown,
        // the view steps, and the next one comes in from the other side; otherwise it springs home.
        // It used to step the moment the drag passed a threshold — a jump in one frame, with the
        // finger still moving.
        val pageX = remember { androidx.compose.animation.core.Animatable(0f) }
        val pageGestures = Modifier
            .pointerInput(mode, daysAcross) {
                val width = size.width.toFloat()
                val flick = 800.dp.toPx()
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var travel = 0f
                    var rise = 0f
                    var claimed = false
                    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        // One finger only: two is a pinch, and the timeline is listening for it.
                        if (event.changes.size > 1) { claimed = false; break }
                        val d = change.positionChange()
                        travel += d.x
                        rise += d.y
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!claimed && kotlin.math.abs(travel) > PAGE_SWIPE.toPx() &&
                            kotlin.math.abs(travel) > kotlin.math.abs(rise) * 2
                        ) claimed = true
                        if (claimed) {
                            change.consume()
                            scope.launch { pageX.snapTo(travel) }
                        }
                    }
                    if (!claimed) {
                        if (pageX.value != 0f) scope.launch { pageX.animateTo(0f) }
                        return@awaitEachGesture
                    }
                    val v = tracker.calculateVelocity().x
                    val forward = travel < 0
                    val go = kotlin.math.abs(travel) > width / 4f && (if (forward) v < flick / 4 else v > -flick / 4) ||
                        (if (forward) v < -flick else v > flick)
                    scope.launch {
                        if (go) {
                            val out = if (forward) -width else width
                            pageX.animateTo(out, androidx.compose.animation.core.tween(140))
                            vm.step(if (forward) 1 else -1)
                            pageX.snapTo(-out * 0.35f)
                            pageX.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))
                        } else {
                            pageX.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium))
                        }
                    }
                }
            }
            // After the gesture, so the finger is read in the page's own place, not the moved one.
            .graphicsLayer {
                translationX = pageX.value
                alpha = 1f - (kotlin.math.abs(pageX.value) / (size.width.coerceAtLeast(1f))) * 0.6f
            }

        // What is on the day you tapped. Hoisted out of the layout because the month now draws it
        // in two places — under the grid on a phone, beside it on a tablet — and the two must be
        // the same list rather than two lists that drift.
        val dayPane: @Composable (Modifier) -> Unit = { paneModifier ->
            // Another day is another page of the same diary: what was on the old one goes, then
            // the new day comes up. Keyed by the day alone, so a row added or taken off the day
            // you are on moves on its own instead of fading the whole pane.
            androidx.compose.animation.AnimatedContent(
                targetState = DayPaneView(selected, items, itemsLoaded),
                contentKey = { it.day },
                transitionSpec = { ie.shoonya.yantra.ui.components.swapThrough(rise = 14, sizeAnimated = false) },
                modifier = paneModifier,
                label = "dayPane",
            ) { pane ->
            Column(Modifier.fillMaxSize()) {
                // The day you picked, headed the way Home heads a day: its name large, today
                // highlighted, the date and how much is on it at the far edge.
                val now = LocalDate.now()
                Heading(
                    text = Dates.dayName(pane.day, now),
                    note = listOfNotNull(
                        Dates.besideName(pane.day, now),
                        pane.items.size.takeIf { it > 0 }?.let { "$it on it" },
                    ).joinToString(" · "),
                    large = true,
                    highlighted = pane.day == now,
                    modifier = Modifier.padding(horizontal = PAGE_MARGIN),
                )
                if (!pane.loaded) {
                    // Not read yet: keep the room, say nothing.
                } else if (pane.items.isEmpty()) {
                    Note("Nothing on this day.", Modifier.padding(horizontal = PAGE_MARGIN, vertical = 12.dp))
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                    ) {
                        items(pane.items, key = { it.nodeId + it.sortKey }) { item ->
                            // The first reading is simply there; a row added, moved or gone
                            // afterwards travels.
                            DayRow(item, pane.day, arrives(fadeIn = itemsSettled)) { openItem(item, vm, scope, nav, context, { d -> vm.openLocally(d) { id -> nav.navigate(Routes.node(id)) } }) { t -> sheet = t } }
                        }
                    }
                }
            }
            }
        }

        // Month and the hours are two different pictures, so changing between them fades through:
        // the old one goes, the new one comes up. Day and the multi-day view are one planner at
        // two spans and stay one piece — keyed so, so the hour scroll and the pager inside it are
        // kept rather than rebuilt.
        androidx.compose.animation.AnimatedContent(
            targetState = mode,
            contentKey = { it == CalendarMode.MONTH },
            transitionSpec = { ie.shoonya.yantra.ui.components.swapThrough(rise = 24, sizeAnimated = false) },
            modifier = Modifier.fillMaxWidth().weight(1f),
            label = "calendarMode",
        ) { shownMode ->
        val shownTwoPane = shownMode == CalendarMode.MONTH && widthDp >= MONTH_TWO_PANE
        Column(Modifier.fillMaxSize()) {
            when (shownMode) {
                // The month, and the day you tapped — stacked on a phone, side by side on a tablet.
                //
                // Capping the whole column was the wrong answer to a stretched grid. It left 460dp
                // marooned in the middle of a thousand, with half the width of the screen holding
                // nothing at all — and the day list, which *does* want room, squeezed into the same
                // 460dp as the grid that cannot use any more. The cap belongs on the grid alone. Two
                // panes is also the shape the day view already has: the thing you are reading, and
                // what is on it.
                CalendarMode.MONTH -> if (shownTwoPane) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        // The grid takes what a grid needs and no more; the day list takes the rest.
                        // Weighting them evenly instead put the spare width *between* them — the grid
                        // capped and centred in an over-wide pane, adrift from the month heading and
                        // the page title that are hard against the left margin above it.
                        MonthGrid(
                            month = month,
                            selected = selected,
                            days = days,
                            onSelect = vm::select,
                            modifier = Modifier
                                .width(CONTENT_MAX_WIDTH)
                                .padding(horizontal = 12.dp),
                        )
                        // The same hairline the day view puts between the timeline and the rail: two
                        // panes on one screen have to read as two surfaces.
                        // Space between the two panes, and nothing drawn in it.
                        Spacer(Modifier.width(YantraSpace.l))
                        dayPane(Modifier.weight(1f).fillMaxHeight())
                    }
                } else MonthPager(
                    month = month,
                    onPage = vm::page,
                ) { shown ->
                    MonthGrid(
                        month = shown,
                        selected = selected,
                        days = days,
                        onSelect = vm::select,
                        // Less than the page margin by a cell's own slack, so the first column's
                        // numbers sit over the margin and not inside it.
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                // One planner, two spans. The multi-day view used to be a picture — nothing on it
                // could be dragged, stretched, tapped out or filled from the rail, which meant that to
                // change anything about Tuesday you first had to go to Tuesday.
                CalendarMode.WEEK, CalendarMode.DAY -> DayWithRail(
                    span = if (shownMode == CalendarMode.DAY) listOf(selected) else TimelineLayout.span(selected, daysAcross),
                    day = selected,
                    items = items,
                    days = days,
                    shelves = rail,
                    railLoaded = railLoad != null,
                    shelf = shelf,
                    armed = armed,
                    railOpen = railOpen,
                    sideBySide = widthDp >= TABLET_WIDTH,
                    onShelf = vm::setShelf,
                    onArm = vm::arm,
                    onOpenTask = { nav.navigate(Routes.node(it)) },
                    onOpen = { openItem(it, vm, scope, nav, context, { d -> vm.openLocally(d) { id -> nav.navigate(Routes.node(id)) } }) { t -> sheet = t } },
                    onNewEvent = { onDay, at -> vm.select(onDay); sheet = EventSheetTarget(null, null, at) },
                    onMark = { from, to -> vm.select(from.toLocalDate()); marked = from..to },
                    onSit = vm::createSitting,
                    onSpan = vm::spanTo,
                    onSelectDay = vm::select,
                    onHourHeight = { hourHeight = it },
                    modifier = Modifier.weight(1f),
                    onPage = vm::select,
                )
            }

            // Stacked under the grid, on the screens where there is no room beside it.
            if (shownMode == CalendarMode.MONTH && !shownTwoPane) {
                Spacer(Modifier.height(8.dp))
                dayPane(Modifier.fillMaxSize())
            }
        }
        }
        }

        // Today, only when it is not a no-op — CALENDAR_UI.md §1.
        //
        // A button for where you already are can only ever do nothing, which is the same reasoning
        // that removed the home mark from Home's own bar. It sits above the bar rather than in it
        // so the bar's three positions never move.
        CalendarBar(
            mode = mode,
            days = daysAcross,
            onMode = vm::setMode,
            railOpen = railOpen,
            showRail = mode != CalendarMode.MONTH,
            onRail = { railOpen = !railOpen },
            onCreate = { sheet = EventSheetTarget(null, null) },
        )
    }

    }

    sheet?.let { target ->
        EventSheet(
            initial = target.event,
            day = selected,
            atTime = target.at,
            length = target.length,
            forTitle = target.forTitle,
            onOpenTask = target.event?.forTaskId?.let { id -> { nav.navigate(Routes.node(id)) } },
            // Lands on the new task, because the reason to convert is that you have something to
            // write — and the node is the same node, so anything already written is already there.
            onTurnIntoTask = target.nodeId?.let { id ->
                { vm.turnIntoTask(id) { taskId -> nav.navigate(Routes.node(taskId)) } }
            },
            onSave = { vm.save(target.nodeId, it) },
            onDelete = target.nodeId?.let { id -> { vm.delete(id) } },
            onDismiss = { sheet = null },
        )
    }

    marked?.let { range ->
        PickForRange(
            shelves = rail,
            shelvesLoaded = railLoad != null,
            shelf = shelf,
            onShelf = vm::setShelf,
            from = range.start,
            to = range.endInclusive,
            onTask = { task ->
                vm.createSitting(task.nodeId, range.start, java.time.Duration.between(range.start, range.endInclusive))
                marked = null
            },
            onEvent = {
                sheet = EventSheetTarget(
                    null, null, range.start.toLocalTime(),
                    java.time.Duration.between(range.start, range.endInclusive),
                )
                marked = null
            },
            onDismiss = { marked = null },
        )
    }
}


/**
 * Mark the time, then say what it is for — CALENDAR_PLAN.md §13B.
 *
 * The inverse of the rail, and it suits the opposite mood: not "where does this task go" but "I have
 * two free hours on Thursday afternoon, what should be in them?". The same four buckets, because a
 * second way of listing the same tasks is a second thing to learn.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PickForRange(
    shelves: Map<RailBucket, List<ie.shoonya.yantra.data.db.RailTask>>,
    shelvesLoaded: Boolean,
    shelf: RailBucket,
    onShelf: (RailBucket) -> Unit,
    from: java.time.LocalDateTime,
    to: java.time.LocalDateTime,
    onTask: (ie.shoonya.yantra.data.db.RailTask) -> Unit,
    onEvent: () -> Unit,
    onDismiss: () -> Unit,
) {
    val y = Yantra.colors
    // The app's own sheet (C13): one surface, one handle, one title size for every sheet.
    ie.shoonya.yantra.ui.components.YantraSheet(onDismiss = onDismiss, title = "What is this time for?", spacing = YantraSpace.s) {
        Text(
            Clock.range(from.toLocalTime(), to.toLocalTime()),
            style = YantraTextStyles.instrument,
            color = y.textMuted,
        )
        // The same control as the rail, so the two ways in are two moods rather than two
        // interfaces. Armed is null throughout: here a tap *is* the answer, so there is no
        // intermediate state to hold and nothing to un-arm.
        TaskRail(
            shelves = shelves,
            shelf = shelf,
            loaded = shelvesLoaded,
            day = from.toLocalDate(),
            armed = null,
            onShelf = onShelf,
            onArm = { it?.let(onTask) },
            onOpen = { },
            shareTitles = false,
            modifier = Modifier.weight(1f, fill = false).padding(bottom = YantraSpace.xs),
        )
        // A secondary act is a word, not an accent link.
        ie.shoonya.yantra.ui.components.WordKey("Something else — make an event", onClick = onEvent)
    }
}

/** The day pane's content: the day, what is on it, and whether that has been read yet. */
private data class DayPaneView(val day: LocalDate, val items: List<DayItem>, val loaded: Boolean)

/** What the sheet is open on: an existing event, or nothing at all for a new one. */
private data class EventSheetTarget(
    val nodeId: String?,
    val event: ie.shoonya.yantra.data.format.EventRef?,
    val at: java.time.LocalTime? = null,
    /** The length a drag asked for, if that is how this was opened. */
    val length: java.time.Duration? = null,
    /** The title a sitting borrows, resolved before the sheet opens. */
    val forTitle: String? = null,
)

/**
 * Everything with a page opens its page — CALENDAR_PLAN.md §28.
 *
 * This used to send your own event to a sheet and somebody else's meeting to a page, which made an
 * event look like two different kinds of thing depending on who wrote it. It is one node type, and
 * one node type should have one behaviour.
 *
 * The old rule — "an event opens where it can be changed" — was right when the page had no way to
 * change one. The header carries **Edit** now, so the page *is* where it can be changed, and it is
 * also where the notes are.
 *
 * **A sitting is the exception, and stays one.** It has no title of its own by design — it borrows
 * the task's — so it has nothing a page could be about. The thing you tapped was a piece of time,
 * and moving it or giving it back is what you came to do; the task it belongs to is one row away
 * inside the sheet.
 */
private fun openItem(
    item: DayItem,
    vm: CalendarViewModel,
    scope: kotlinx.coroutines.CoroutineScope,
    nav: NavHostController,
    context: android.content.Context,
    onDevice: (DayItem.Device) -> Unit,
    open: (EventSheetTarget) -> Unit,
) {
    // Somebody else's meeting opens as **a node of yours** — CALENDAR_PLAN.md §23. Made on the
    // first tap and found on every one after, so there is one page for one meeting, reached the
    // one way: by tapping the block. Where it lives, and how to get back to the app that owns it,
    // are on that page.
    if (item is DayItem.Device) {
        onDevice(item)
        return
    }
    if (item is DayItem.Event) {
        scope.launch {
            val event = vm.eventFor(item.nodeId) ?: return@launch
            val forTask = event.forTaskId
            if (forTask != null) {
                open(EventSheetTarget(item.nodeId, event, forTitle = vm.titleOf(forTask)))
            } else {
                nav.navigate(Routes.node(item.nodeId))
            }
        }
    } else {
        nav.navigate(Routes.node(item.nodeId))
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selected: LocalDate,
    days: CalendarDays,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    val grid = monthGrid(month.atDay(1))
    val today = LocalDate.now()

    Column(modifier.fillMaxWidth()) {
        val locale = LocalConfiguration.current.locales[0]
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
            grid.take(7).forEach { d ->
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    fontSize = YantraType.caption,
                    fontWeight = FontWeight.W600,
                    color = y.textDim,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        // The same cell as Home's week strip, seven to a row for as many rows as the month has:
        // today solid, the day you picked on the faint disc, a dot under a day with something on
        // it. It was a grid of its own — a wash for today, an outline for the pick, and up to three
        // short dashes for "how many" that nobody could count at that size.
        grid.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    DayCell(
                        number = day.dayOfMonth,
                        spoken = Dates.long(day),
                        isToday = day == today,
                        faded = YearMonth.from(day) != month,
                        chosen = day == selected,
                        marked = !days[day].isNullOrEmpty(),
                        onClick = { onSelect(day) },
                        minHeight = CELL_HEIGHT,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayRow(item: DayItem, day: java.time.LocalDate, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val y = Yantra.colors
    val hour = when (item) {
        is DayItem.Event -> if (item.allDay) "all day" else Clock.format(item.start.toLocalTime())
        is DayItem.Device -> if (item.allDay) "all day" else Clock.format(item.start.toLocalTime())
        is DayItem.Task -> if (item.hasTime) Clock.format(item.at.toLocalTime()) else "due"
    }
    val sub = when (item) {
        is DayItem.Event -> listOfNotNull(
            item.location,
            if (!item.allDay && item.end != item.start) "until ${Clock.format(item.end.toLocalTime())}" else null,
        ).joinToString(" · ")
        is DayItem.Device -> listOfNotNull("From your calendar", item.location).joinToString(" · ")
        is DayItem.Task -> ""
    }
    if (item is DayItem.Task) {
        // A task is the task row every screen draws (TaskRowBody), with the hour in the glyph's
        // place. Its line is read like the Week's: the day you are looking at goes unsaid, and a
        // timed task's hour is already the slot. Events and device events keep the Line below —
        // they are not tasks, and do not pretend to be.
        val entry = ie.shoonya.yantra.ui.components.LocalRowMeta.current[item.nodeId]
        val meta = androidx.compose.runtime.remember(entry, day, item.done, item.hasTime) {
            entry?.partsUnder(day, done = item.done, timing = item.hasTime).orEmpty()
        }
        Row(
            modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
        ) {
            ie.shoonya.yantra.ui.components.TaskRowBody(
                taskId = item.nodeId,
                title = androidx.compose.ui.text.AnnotatedString(item.title),
                style = androidx.compose.material3.LocalTextStyle.current.copy(
                    fontSize = YantraType.row,
                    fontWeight = FontWeight.W500,
                    color = if (item.done) y.textDim else y.textPrimary,
                ),
                done = item.done,
                meta = meta,
                modifier = Modifier.weight(1f),
                lead = {
                    Text(
                        hour,
                        fontSize = YantraType.label,
                        fontWeight = FontWeight.W600,
                        color = y.textDim,
                        maxLines = 1,
                        modifier = Modifier.width(HOUR_COLUMN).alignByBaseline(),
                    )
                },
            )
        }
        return
    }
    // A row like any other row in the app: the hour where a list has its glyph, the words, and
    // nothing round them. Each was a bordered card with the time in a monospaced face — a
    // timetable printed on tiles.
    Line(
        title = item.title,
        modifier = modifier,
        note = sub.ifEmpty { null },
        struck = item is DayItem.Task && item.done,
        onClick = onOpen,
        opens = (item as? DayItem.Task)?.nodeId,
        leadWidth = HOUR_COLUMN,
        lead = {
            Text(
                hour,
                fontSize = YantraType.label,
                fontWeight = FontWeight.W600,
                // An appointment's hour is in the full ink because it is the thing with a fixed
                // place in the day; a task that is merely due on it is dim. Not the accent: that is
                // the user's effort (DESIGN §2.1).
                color = if (item is DayItem.Event) y.textPrimary else y.textDim,
                maxLines = 1,
            )
        },
        trailing = if (item is DayItem.Event && item.repeating) ({
            YantraIcon(YantraMark.Repeat, tint = y.textDim, contentDescription = "Repeats")
        }) else null,
    )
}

/** Wide enough for "all day" at the size an hour is set in, so every row's words start together. */
private val HOUR_COLUMN = 60.dp

/** Month, week or day — one pill with three segments, in the header's actions. */
/**
 * The calendar's own bar — CALENDAR_UI.md §1.
 *
 * Three positions, and the make-something key is the same object as Home's: 56dp at
 * [YantraRadius.sheet], in the same corner, so it is one thing on both board screens rather than
 * two things that happen to do the same job.
 *
 * **Edge-aligned, not centred**, and that is a measurement rather than a taste. The mode pill is
 * about 184dp; a centred 56dp key needs its left edge at about 167dp, so the two collide on a
 * 390dp phone. The honest resolutions were edge alignment or a cycling mode key, and a key that
 * hides two of three modes behind a tap is not what a tool does.
 */
/** How far sideways before a drag is a page turn rather than a wobble on the way to something else. */
private val PAGE_SWIPE = 56.dp

@Composable
private fun CalendarBar(
    mode: CalendarMode,
    days: Int,
    onMode: (CalendarMode) -> Unit,
    railOpen: Boolean,
    showRail: Boolean,
    onRail: () -> Unit,
    onCreate: () -> Unit,
) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(y.page)
            .padding(start = BAR_MARGIN, end = BAR_MARGIN, top = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Words, as on Home's dock: the view you are in at full ink, the others dim.
        // The tabs give way if the row runs short, never the keys: measured last, they take what
        // the keys leave. The add key was being squeezed into an oval when the rail key appeared.
        WordTabs(
            options = CalendarMode.entries.map { if (it == CalendarMode.WEEK && days < 7) "$days days" else it.label },
            selected = CalendarMode.entries.indexOf(mode),
            onSelect = { onMode(CalendarMode.entries[it]) },
            modifier = Modifier.weight(1f, fill = false).padding(end = 10.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The rail, as a key rather than the word "Tasks". Accent-filled while open, which is the
            // state it was already reporting in colour — now it reports it as a control that looks
            // pressed.
            if (showRail) {
                ie.shoonya.yantra.ui.components.BarKey(
                    YantraMark.List,
                    contentDescription = if (railOpen) "Hide tasks" else "Show tasks",
                    onClick = onRail,
                    on = railOpen,
                    modifier = Modifier.testTag("railToggle"),
                )
                Spacer(Modifier.width(10.dp))
            }
            // The same object as Home's, in the same corner — see [AddKey].
            ie.shoonya.yantra.ui.components.AddKey(
                onClick = onCreate,
                contentDescription = "New event",
                modifier = Modifier.testTag("newEvent"),
            )
        }
    }
}



/**
 * The month grid as pages: the next month sits beside this one and comes in under the finger, the
 * way Home's two sides do. Settling on a page shows that month; it leaves the chosen day alone.
 */
@Composable
private fun MonthPager(
    month: java.time.YearMonth,
    onPage: (java.time.YearMonth) -> Unit,
    content: @Composable (java.time.YearMonth) -> Unit,
) {
    val base = remember { java.time.YearMonth.now() }
    val origin = 5000
    fun monthOf(page: Int) = base.plusMonths((page - origin).toLong())
    fun pageOf(m: java.time.YearMonth) = origin + java.time.temporal.ChronoUnit.MONTHS.between(base, m).toInt()
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = pageOf(month)) { origin * 2 }
    LaunchedEffect(month) {
        val want = pageOf(month)
        if (pager.currentPage != want) {
            if (kotlin.math.abs(pager.currentPage - want) <= 1) pager.animateScrollToPage(want) else pager.scrollToPage(want)
        }
    }
    // The month on show now, not the one this effect started with (the day pager's bug, too):
    // paging back to the first month looked like no change and the title stayed put.
    val shownMonth by androidx.compose.runtime.rememberUpdatedState(month)
    val pageTo by androidx.compose.runtime.rememberUpdatedState(onPage)
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p ->
            if (monthOf(p) != shownMonth) pageTo(monthOf(p))
        }
    }
    androidx.compose.foundation.pager.HorizontalPager(
        state = pager,
        beyondViewportPageCount = 1,
        key = { it },
        verticalAlignment = Alignment.Top,
    ) { page -> content(monthOf(page)) }
}
