package ie.shoonya.yantra.ui.home

import ie.shoonya.yantra.ui.components.startedWash
import ie.shoonya.yantra.ui.components.swipeToStart
import ie.shoonya.yantra.ui.components.TodayKey
import ie.shoonya.yantra.ui.format.Clock
import ie.shoonya.yantra.ui.format.Durations
import ie.shoonya.yantra.ui.format.Dates
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import ie.shoonya.yantra.ui.components.carried
import ie.shoonya.yantra.ui.components.sharedTitle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import ie.shoonya.yantra.data.capture.CaptureParse
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.calendar.CalendarDays
import ie.shoonya.yantra.ui.calendar.CalendarViewModel
import ie.shoonya.yantra.ui.calendar.DayItem
import ie.shoonya.yantra.ui.calendar.Lifted
import ie.shoonya.yantra.ui.calendar.PageLine
import ie.shoonya.yantra.ui.calendar.RailBucket
import ie.shoonya.yantra.ui.calendar.RowDress
import ie.shoonya.yantra.ui.calendar.Place
import ie.shoonya.yantra.ui.calendar.mondayOf
import ie.shoonya.yantra.ui.calendar.placeInView
import ie.shoonya.yantra.ui.calendar.weekIndex
import ie.shoonya.yantra.ui.calendar.leftToday
import ie.shoonya.yantra.ui.calendar.dayLines
import ie.shoonya.yantra.ui.calendar.hasOpen
import ie.shoonya.yantra.ui.calendar.headIndex
import ie.shoonya.yantra.ui.calendar.monthTitle
import ie.shoonya.yantra.ui.calendar.somedayLines
import ie.shoonya.yantra.ui.calendar.weekOf
import ie.shoonya.yantra.ui.calendar.weekName
import ie.shoonya.yantra.ui.components.ElapsedSlot
import ie.shoonya.yantra.ui.components.INK_STRIKE_MS
import ie.shoonya.yantra.ui.components.InkStrike
import ie.shoonya.yantra.ui.components.LocalCompletionTempo
import ie.shoonya.yantra.ui.components.LocalYantraHaptics
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.components.Heading
import ie.shoonya.yantra.ui.components.DayCell
import ie.shoonya.yantra.ui.components.WordKey
import ie.shoonya.yantra.ui.components.PAGE_MEASURE
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.TaskState
import ie.shoonya.yantra.ui.components.YantraCheckbox
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.rememberCaptureHighlight
import ie.shoonya.yantra.ui.components.timingTaskId
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import kotlin.math.roundToInt

/**
 * The week Home: where the app opens.
 *
 * A run of weeks you scroll through, and in each the days that have something on them: a
 * heading, what is on it, and a blank line to write the next thing on. Above it, a strip of seven
 * dates that follows wherever you have scrolled to — and that is all the navigation there is.
 * There is no week to page between and no date to pick first: you scroll, the strip keeps up, and
 * tapping a date takes you there.
 *
 * The reasons it is this shape are the reasons a paper planner still works. **Many days at once**,
 * so moving something to Thursday does not begin with going to Thursday. **No hours**, because
 * most of what a week holds has a day and not a time; the calendar is still where a task is given
 * an hour. **A line left to write on** under a day, so the way to add a thing to Wednesday is to
 * write it under Wednesday — no sheet, no date picker.
 *
 * **What has nothing on it is not here** — not a day, and not a week. Paper prints all seven days
 * whether you use them or not, and on a phone that was most of the page: a week with two things in
 * it was seven headings and seven empty lines. So the list is only what there is: the days that
 * have something, under the name of their week, and today.
 *
 * **The strip is where the rest is.** It holds all seven dates of a week, and it turns a week at a
 * time under a sideways swipe whether or not the list has anything to scroll to there. A date on
 * it with nothing under it is how you ask for that day: tap it and the day opens, with its line to
 * write on. The strip follows the list when you scroll, and leads it when you turn it by hand.
 *
 * **Space does the ruling.** There is not a drawn line on the page: a day is its name, what is on
 * it, and the gap before the next one. It was ruled like a notebook once — a bar under every
 * heading and a hairline under every row — and on a phone that is forty lines a screen, each as
 * loud as the words between them.
 *
 * **Large type, in three places and no others.** The greeting when you arrive; *Today*, which is
 * also the one word on the page run over with a highlighter; and the name of each week that has
 * something in it. Everything else — the month, a day's name, a task, a list — is the size of a
 * task or smaller. Large type everywhere is a page with no large type on it: it only reads as large
 * beside something small, so each large word here is set against a quiet one a third its size.
 *
 * It keeps the two laws without a new one. Structure is neutral: text and space. The accent is
 * spent on one thing, today — its highlight and its date on the strip — and on what was
 * always the accent's: a finished task's bindu and strike, and a running clock. Priority stays on
 * the glyph's frame. Nothing else on a line has a colour except the dot that says which
 * repository it is in, and that only appears when there is more than one.
 */
@Composable
internal fun WeekHome(
    nav: NavHostController,
    openCount: Int,
    bookedMinutes: Int,
    modifier: Modifier = Modifier,
) {
    val vm: CalendarViewModel = viewModel(key = "week-home") { CalendarViewModel(container()) }
    val items by vm.week.collectAsStateWithLifecycle()
    val settled = ie.shoonya.yantra.ui.components.rememberSettled(items.isNotEmpty())
    val dress by vm.dress.collectAsStateWithLifecycle()
    val weekMeta by vm.weekMeta.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val rail by vm.rail.collectAsStateWithLifecycle()
    val knownLabels by vm.knownLabels.collectAsStateWithLifecycle()
    val knownLists by vm.knownLists.collectAsStateWithLifecycle()
    val people by vm.assignable.collectAsStateWithLifecycle()
    val highlight = rememberCaptureHighlight(knownLabels, knownLists, people)
    val labelNames = remember(knownLabels) { knownLabels.map { it.name } }
    val timing = timingTaskId()
    val haptics = LocalYantraHaptics.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val y = Yantra.colors

    // Asked of the clock on every return rather than once: Home outlives midnight, and a heading
    // still calling yesterday "Today" is the kind of wrong that is believed.
    var today by remember { mutableStateOf(LocalDate.now()) }
    // A permission granted in Settings, or a calendar ticked there, cannot reach this screen as a
    // Flow. Asking again on resume is the cheap and correct answer: it is one provider query.
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        vm.overlayChanged()
        onPauseOrDispose { }
    }

    val days = vm.weekDays
    // The one empty day that is on the page because it was asked for: its date was tapped on the
    // strip. One, and not a set — the next one asked for takes its place, and going back to today
    // puts it away — so empty days do not gather on a page that was cleared of them.
    var opened by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val lines = remember(days, items, pending, today, opened) { dayLines(days, items, pending, today, opened) }
    val someday = remember(rail, pending) { somedayLines(rail[RailBucket.UNDATED].orEmpty(), pending) }
    val currentLines by rememberUpdatedState(lines)
    val currentSomeday by rememberUpdatedState(someday)

    var showingSomeday by rememberSaveable { mutableStateOf(false) }

    // Opened on today. The index is taken from the first set of lines, which is the week still
    // waiting on its data — that is fine, because the list anchors on the heading's key and stays
    // on it as the rows above arrive.
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = remember { headIndex(lines, today).coerceAtLeast(0) },
    )
    val somedayState = rememberLazyListState()

    // Where the page is, read off what has reached the top of the screen: a week always, and a
    // day in it unless what is at the top is only the week's name.
    val nearTop = with(density) { NEAR_TOP.roundToPx() }
    val inView by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val shown = currentLines
            placeInView(
                firstVisible = shown.getOrNull(listState.firstVisibleItemIndex),
                nearTop = info.visibleItemsInfo.filter { it.offset <= nearTop }.mapNotNull { shown.getOrNull(it.index) },
            )
        }
    }
    val place = inView ?: Place(mondayOf(today), today)

    // The week the strip was turned to by hand, when the list has nothing there to scroll to.
    // The strip follows the list; this is the one time it leads. It is given up the moment the
    // list is scrolled or a date is picked, and the strip goes back to following.
    var browsed by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling -> if (scrolling) browsed = null }
    }
    val stripWeek = browsed ?: place.week
    // While the strip is somewhere the list is not, no date on it is where you are.
    val dayOnPage = if (browsed == null) place.day else null
    val week = remember(stripWeek) { weekOf(stripWeek) }

    // The greeting is for arriving: it shows while today's heading is where you left it at the
    // top, and gives its room to the list the moment you scroll. It is read off the list's own
    // first item, never off where the content ended up after the header changed size — that way
    // round is a loop, and the header would open and shut several times a second.
    val greetingLimit = with(density) { GREETING_HOLDS.roundToPx() }
    // Asked of where today's heading actually is on screen, not of whether it is the very first
    // line: coming back to today often leaves a line above it (yesterday's empty one), and the
    // greeting used to vanish then and come back later, seemingly at random. Within the top of the
    // list it shows; scrolled away, or not on screen, it does not. Item offsets are measured inside
    // the list, so the header growing or shrinking does not move them — no loop.
    val greetingRoom = with(density) { GREETING_WITHIN.roundToPx() }
    val atHome by remember {
        derivedStateOf {
            val at = currentLines.indexOfFirst { it is PageLine.Head && it.section == today }
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at }
            info != null && info.offset in -greetingLimit..greetingRoom
        }
    }

    /** Brings a line to the top. From Someday there is nothing to travel through, so it lands. */
    fun bringToTop(animate: Boolean, index: suspend () -> Int) {
        val cameFromSomeday = showingSomeday
        showingSomeday = false
        scope.launch {
            val at = index()
            if (animate && !cameFromSomeday) listState.animateScrollToItem(at) else listState.scrollToItem(at)
        }
    }

    fun goTo(day: LocalDate, animate: Boolean = true) {
        if (day < days.first() || day > days.last()) return
        // A day with nothing on it is not on the page until it is asked for, and this is the
        // asking: it opens, with its line to write on.
        val wasHidden = headIndex(currentLines, day) < 0
        if (wasHidden) opened = day
        browsed = null
        bringToTop(animate) {
            // The heading is not in the list until the page has been put together again with the
            // day in it, and not there to be scrolled to until that has been laid out.
            val at = snapshotFlow { headIndex(currentLines, day) }.first { it >= 0 }
            if (wasHidden) withFrameNanos { }
            at
        }
    }

    /**
     * Turns the strip to a week, by its Monday. A week that is on the page is scrolled to — the
     * week you are in, to today — and the strip follows as it always does. A week with nothing in
     * it is not on the page, so the strip goes there alone and the list stays where it is.
     */
    fun turnTo(start: LocalDate) {
        if (start < mondayOf(days.first()) || start > mondayOf(days.last())) return
        if (start == mondayOf(today)) return goTo(today, animate = false)
        val at = weekIndex(currentLines, start)
        if (at < 0) {
            showingSomeday = false
            browsed = start
        } else {
            browsed = null
            bringToTop(animate = false) { at }
        }
    }

    // ---- picking a task up, and where it can be put down ----
    //
    // Held, then carried — onto a date on the strip, onto Someday, or onto another day in the list.
    // The gesture lives on the screen rather than on each row, because a row scrolled out of sight
    // while it is being carried leaves composition, and a gesture that dies with its row drops the
    // task wherever the list happened to be. Everything is measured in root coordinates, since the
    // strip and the list are different parts of the tree.
    var lifted by remember { mutableStateOf<Lifted?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var listBounds by remember { mutableStateOf(Rect.Zero) }
    val targets = remember { mutableStateMapOf<Any, Rect>() }

    /** The line under a point on screen, in whichever list is showing. */
    fun lineAt(root: Offset): PageLine? {
        if (!listBounds.contains(root)) return null
        val state = if (showingSomeday) somedayState else listState
        val shown = if (showingSomeday) currentSomeday else currentLines
        val at = root.y - listBounds.top + state.layoutInfo.viewportStartOffset
        val hit = state.layoutInfo.visibleItemsInfo.firstOrNull { at >= it.offset && at < it.offset + it.size }
        return hit?.let { shown.getOrNull(it.index) }
    }

    /** Where a carried task would land: a date, [SOMEDAY], or null when over nothing. */
    fun landingAt(root: Offset): Any? {
        targets.entries.firstOrNull { it.value.contains(root) }?.let { return it.key }
        val line = lineAt(root) ?: return null
        // A week's name is not a day: a task let go over it goes back where it came from.
        if (line is PageLine.Week) return null
        return line.section ?: SOMEDAY
    }

    // Derived, so the page recomposes when the place under the finger changes — a few times in a
    // drag — and not on every move of the finger, which is every frame of it.
    val landingFn = androidx.compose.runtime.rememberUpdatedState<(Offset) -> Any?> { landingAt(it) }
    val landing: Any? by remember {
        androidx.compose.runtime.derivedStateOf {
            lifted?.let { held -> landingFn.value(finger)?.takeIf { it != (held.from ?: SOMEDAY) } }
        }
    }

    // The page follows a task carried to its bottom edge — next week is not on screen when you
    // pick something up on Monday. Not at the top: up there is the strip, which is the faster way
    // to any date, and a list scrolling away under a finger aiming for it would be in the way.
    LaunchedEffect(lifted) {
        if (lifted == null) return@LaunchedEffect
        val edge = with(density) { 88.dp.toPx() }
        while (true) {
            withFrameNanos { }
            val over = finger.y - (listBounds.bottom - edge)
            if (listBounds.contains(finger) && over > 0f) {
                (if (showingSomeday) somedayState else listState).scrollBy((over / edge).coerceAtMost(1f) * 20f)
            }
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val candidate = lineAt(origin + down.position)?.liftable ?: return@awaitEachGesture
                    // Still, for as long as a long press takes. Anything else — a scroll, a tap —
                    // was not this, and is left alone.
                    val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var over = false
                        while (!over) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            over = change == null || !change.pressed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        }
                        true
                    }
                    if (interrupted != null) return@awaitEachGesture

                    lifted = candidate
                    finger = origin + down.position
                    haptics?.tick()
                    // On the way *down* the tree from here on, so neither the list nor the row
                    // beneath ever sees the carry: the list does not scroll under the finger and
                    // letting go does not count as tapping the row.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) {
                            change.consume()
                            val to = landingAt(origin + change.position)
                            if (to != null && to != (candidate.from ?: SOMEDAY)) {
                                haptics?.thud()
                                vm.moveTo(candidate.nodeId, to as? LocalDate)
                            }
                            break
                        }
                        finger = origin + change.position
                        change.consume()
                    }
                    lifted = null
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // A line of handwriting, not a line of a spreadsheet: past a readable measure a
                // ruled line only gets longer, and the list name at the end of it gets further
                // from the words it belongs to.
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = PAGE_MEASURE),
        ) {
            HomeTopLine(
                lead = remember(today) { Dates.weekdayLong(today) },
                openCount = openCount,
                bookedMinutes = bookedMinutes,
                onSettings = { nav.navigate(Routes.SETTINGS) },
                modifier = Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 10.dp),
            )

            // The one large word up here, and the app's one line of small talk. It is the size it
            // is because nothing else above the list is: the line over it and the month under it
            // are both small, which is what lets a single word carry the top of the page.
            AnimatedVisibility(
                visible = atHome && !showingSomeday,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Text(
                    remember { timeOfDayWord() },
                    style = YantraTextStyles.hero,
                    color = y.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, bottom = 10.dp)
                        .semantics { heading() },
                )
            }

            MonthBar(
                title = monthTitle(week, today),
                // A way back is only worth drawing when there is somewhere to come back from.
                showToday = showingSomeday || dayOnPage != today,
                somedayCount = (someday.size - 2).coerceAtLeast(0),
                somedayOn = showingSomeday,
                somedayLanding = landing == SOMEDAY,
                onToday = {
                    opened = null
                    goTo(today)
                },
                onSomeday = { showingSomeday = !showingSomeday },
                onSomedayBounds = { targets[SOMEDAY] = it },
            )

            WeekStrip(
                week = week,
                today = today,
                // Someday is not a day, so while it is showing no date is where you are.
                dayOnPage = if (showingSomeday) null else dayOnPage,
                items = items,
                landing = landing as? LocalDate,
                reachable = days.first()..days.last(),
                onDay = { goTo(it) },
                onStep = { forward -> turnTo(stripWeek.plusWeeks(forward.toLong())) },
                onBounds = { day, rect -> targets[day] = rect },
                onGone = { day -> targets.remove(day) },
            )

            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { listBounds = it.boundsInRoot() },
            ) {
                // The list ends with room under it for its last day to be brought to the top like
                // any other — which, now that the list is only what there is, is often the only
                // reason today can be at the top at all: a page that is today and tomorrow is
                // shorter than the screen. It is taken from the list's own height once that is
                // known, so it gives way to the keyboard, and from the space on offer before then,
                // so the page opens on today on its very first frame.
                val viewport by remember { derivedStateOf { listState.layoutInfo.viewportSize.height } }
                val room = if (viewport > 0) with(density) { viewport.toDp() } else maxHeight
                val rowActions = RowActions(
                    onOpenTask = { nav.navigate(Routes.node(it)) },
                    // Anything that happens opens on its day in the calendar, which is where an
                    // event can be read, moved and edited — and where somebody else's meeting is
                    // turned into a page of yours.
                    onOpenDay = { nav.navigate(Routes.calendar(it.toString())) },
                    onDone = vm::setDone,
                    onWrite = vm::write,
                    onInProgress = vm::setInProgress,
                )
                if (showingSomeday) {
                    Lines(
                        lines = someday,
                        state = somedayState,
                        today = today,
                        dress = dress,
                        chips = weekMeta,
                        timing = timing,
                        lifted = lifted,
                        landing = landing,
                        highlight = highlight,
                        labelNames = labelNames,
                        actions = rowActions,
                        settled = settled,
                        tail = 96.dp,
                    )
                } else {
                    Lines(
                        lines = lines,
                        state = listState,
                        today = today,
                        dress = dress,
                        chips = weekMeta,
                        timing = timing,
                        lifted = lifted,
                        landing = landing,
                        highlight = highlight,
                        labelNames = labelNames,
                        actions = rowActions,
                        settled = settled,
                        tail = (room - SHORTEST_DAY).coerceAtLeast(96.dp),
                        // What is left of today and how much of it is booked: the two facts about the day,
                        // under the day's own name rather than crowded into the top line.
                        todayNote = remember(items, today, bookedMinutes) {
                            listOfNotNull(
                                leftToday(items[today].orEmpty()),
                                bookedMinutes.takeIf { it > 0 }?.let { Durations.short(it) + " booked" },
                            ).joinToString(" · ").ifEmpty { null }
                        },
                    )
                }
            }
        }

        // The task in the hand. A card rather than a row, so it reads as lifted off the page.
        lifted?.let { carried ->
            Text(
                carried.title,
                fontSize = YantraType.row,
                color = y.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .offset {
                        val at = finger - origin
                        IntOffset((at.x - 40.dp.toPx()).roundToInt().coerceAtLeast(8.dp.roundToPx()), (at.y - 64.dp.toPx()).roundToInt())
                    }
                    .widthIn(max = 260.dp)
                    // Lifted by a shadow, not outlined in the accent (design-system C11).
                    .carried()
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

/** Stands in for "no date" where a landing place has to be compared and a null already means none. */
private val SOMEDAY = Any()

/** How close to the top a heading has to come before the page is on its day. */
private val NEAR_TOP = 36.dp

/** The least a day takes up: its heading with the smallest gap above it, and its line to write on. */
private val SHORTEST_DAY = 88.dp

/** How far today's heading may be scrolled before the greeting gives up its room. */
private val GREETING_HOLDS = 24.dp

/** How far down the list today's heading may sit and still count as arriving on today. */
private val GREETING_WITHIN = 140.dp

/** One line. 54dp: a touch target first, and room enough that a task reads as a line of its own. */
private val LINE_HEIGHT = 54.dp

/** The glyph's column, and so the edge every title on the page starts from. */
private val GLYPH_COLUMN = 36.dp


/** Everything a line can ask to have done. One object, so a line does not take five lambdas. */
private class RowActions(
    val onOpenTask: (String) -> Unit,
    val onOpenDay: (LocalDate) -> Unit,
    val onDone: (String, Boolean) -> Unit,
    val onWrite: (String, LocalDate?) -> Unit,
    val onInProgress: (String, Boolean) -> Unit = { _, _ -> },
)

// ---------------------------------------------------------------------------------------------
// Above the list: the month, and seven dates
// ---------------------------------------------------------------------------------------------

/**
 * The month, as the label over the dates it names — and the two places a date cannot take you:
 * back to today, and to Someday.
 *
 * A label and not a title. It is set the way every section label in the app is, because that is
 * what it is: the caption of the strip beneath it. The large word above it is the greeting and the
 * large word below it is Today, and a third between them was one too many.
 *
 * Someday lives here, beside the dates, because that is what it is — the answer to "when" that is
 * not a date. It is always one tap away and takes no line of its own, and a task can be dropped on
 * it the same way it is dropped on a date.
 */
@Composable
private fun MonthBar(
    title: String,
    showToday: Boolean,
    somedayCount: Int,
    somedayOn: Boolean,
    somedayLanding: Boolean,
    onToday: () -> Unit,
    onSomeday: () -> Unit,
    onSomedayBounds: (Rect) -> Unit,
) {
    val y = Yantra.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PAGE_MARGIN).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(title, modifier = Modifier.weight(1f).semantics { heading() })
        // A way back is only drawn when there is somewhere to come back from.
        if (showToday) {
            TodayKey(onClick = onToday)
            Spacer(Modifier.width(4.dp))
        }
        WordKey(
            label = "Someday",
            count = somedayCount,
            ink = when {
                somedayLanding -> y.accentText
                somedayOn -> y.textPrimary
                else -> y.textMuted
            },
            ground = when {
                somedayLanding -> y.accentFill
                somedayOn -> y.neutralChipBg
                else -> Color.Transparent
            },
            onClick = onSomeday,
            // Pulled out to the margin, so the word's own edge and not its padding lines up with
            // the edge every line on the page ends at.
            modifier = Modifier
                .offset(x = 12.dp)
                .onGloballyPositioned { onSomedayBounds(it.boundsInRoot()) }
                .semantics {
                    contentDescription = "Someday, $somedayCount with no date" + if (somedayOn) ", showing" else ""
                },
        )
    }
}

/**
 * Seven dates, Monday to Sunday, for the week the page is on.
 *
 * Seven and not fewer, because this is the only place the screen shows a whole week: the list
 * below holds about two days at a time, and the dates worth having are exactly the ones for days
 * you cannot see. Fixed in place for the same reason — Friday is always the fifth, only the mark
 * for where you are moves, and the row changes once a week rather than once a day.
 *
 * Two marks, and they mean different things. **The filled pill is today**; the soft tile is where
 * you have scrolled to. On today they are the same date, and the pill is enough. The dot
 * underneath says the day still has something on it.
 */
@Composable
private fun WeekStrip(
    week: List<LocalDate>,
    today: LocalDate,
    dayOnPage: LocalDate?,
    items: CalendarDays,
    landing: LocalDate?,
    reachable: ClosedRange<LocalDate>,
    onDay: (LocalDate) -> Unit,
    onStep: (Int) -> Unit,
    onBounds: (LocalDate, Rect) -> Unit,
    onGone: (LocalDate) -> Unit,
) {
    val step by rememberUpdatedState(onStep)
    // Read off the configuration rather than asked of the JVM, so the letters follow a language
    // changed while the app is open.
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    AnimatedContent(
        targetState = week,
        // The one transition up here: next week's dates arrive from the side you are scrolling
        // towards. A fade and a short travel, once, and nothing moves again until the week does.
        transitionSpec = {
            val forward = targetState.first() > initialState.first()
            (fadeIn(tween(200)) + slideInHorizontally(tween(200)) { if (forward) it / 24 else -it / 24 }) togetherWith
                fadeOut(tween(90))
        },
        label = "weekStrip",
        modifier = Modifier
            .fillMaxWidth()
            // 12dp, not the page margin: seven dates across a 360dp phone are then 48dp each, which
            // is the width a date has to be to be pressed, or dropped on, without aiming.
            .padding(horizontal = 12.dp)
            // Sideways on the dates turns a week at a time, for going further than a scroll wants to.
            .pointerInput(Unit) {
                var travel = 0f
                detectHorizontalDragGestures(
                    onDragStart = { travel = 0f },
                    onDragEnd = {
                        if (kotlin.math.abs(travel) > 48.dp.toPx()) step(if (travel < 0) 1 else -1)
                    },
                ) { change, amount -> change.consume(); travel += amount }
            },
    ) { shown ->
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            shown.forEach { day ->
                // Reported while this date is on the strip and withdrawn when it leaves, so a
                // task is never dropped on a date that scrolled off a moment ago.
                androidx.compose.runtime.DisposableEffect(day) { onDispose { onGone(day) } }
                DayCell(
                    number = day.dayOfMonth,
                    spoken = Dates.long(day),
                    letter = day.dayOfWeek.getDisplayName(DateTextStyle.NARROW, locale),
                    isToday = day == today,
                    faded = day < today,
                    chosen = day == dayOnPage,
                    landing = day == landing,
                    marked = hasOpen(items[day].orEmpty()),
                    enabled = day in reachable,
                    onClick = { onDay(day) },
                    modifier = Modifier.weight(1f).onGloballyPositioned { onBounds(day, it.boundsInRoot()) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The list
// ---------------------------------------------------------------------------------------------

@Composable
private fun Lines(
    lines: List<PageLine>,
    state: LazyListState,
    today: LocalDate,
    dress: Map<String, RowDress>,
    chips: Map<String, ie.shoonya.yantra.ui.components.RowMetaEntry>,
    timing: String?,
    lifted: Lifted?,
    landing: Any?,
    highlight: VisualTransformation,
    /** Every label's name, so a `#` typed on a blank line is offered the labels it could mean. */
    labelNames: List<String> = emptyList(),
    actions: RowActions,
    tail: Dp,
    todayNote: String? = null,
    settled: Boolean = true,
) {
    // What a blank line being written on wants offered, drawn in one bar pinned to the top of the
    // keyboard — where the page editor offers its own. Under the line it sank behind the keyboard
    // on a low line and moved the day about as it came and went.
    val dock = remember { mutableStateOf<SuggestDock?>(null) }
    Box(Modifier.fillMaxSize()) {
    androidx.compose.runtime.CompositionLocalProvider(LocalSuggestDock provides dock) {
    LazyColumn(
        state = state,
        // Room for the bar while it is up, so it never sits over the line being written.
        modifier = Modifier.fillMaxSize().imePadding()
            .padding(bottom = if (dock.value != null) DOCK_HEIGHT else 0.dp)
            .testTag("weekHome"),
        contentPadding = PaddingValues(bottom = tail),
    ) {
        itemsIndexed(lines, key = { _, l -> l.key }, contentType = { _, l -> l::class }) { index, line ->
            Box(arrives(settled)) {
            when (line) {
                is PageLine.Head -> {
                    val day = line.section
                    val isLanding = landing == (day ?: SOMEDAY)
                    if (day == null) {
                        Head(name = "Someday", date = "no date", large = true, landing = isLanding, first = true)
                    } else {
                        Head(
                            name = Dates.dayName(day, today),
                            // The top of the page has already said today's date, so today's
                            // heading says what is left of it instead, when there is anything.
                            date = todayNote.takeIf { day == today } ?: Dates.besideName(day, today),
                            large = day == today,
                            highlighted = day == today,
                            landing = isLanding,
                            past = day < today,
                            first = index == 0,
                            underWeek = lines.getOrNull(index - 1) is PageLine.Week,
                        )
                    }
                }

                is PageLine.Week -> {
                    val week = remember(line.start) { weekOf(line.start) }
                    WeekLine(name = weekName(week, today), span = Dates.weekSpan(week), first = index == 0)
                }

                is PageLine.Dated -> when (val item = line.item) {
                    is DayItem.Task -> TaskLine(
                        id = item.nodeId,
                        title = item.title,
                        time = if (item.hasTime) Clock.format(item.at.toLocalTime()) else null,
                        done = item.done,
                        dress = dress[item.nodeId],
                        chips = chips[item.nodeId],
                        section = line.section,
                        timing = timing == item.nodeId,
                        carried = lifted?.nodeId == item.nodeId,
                        onOpen = { actions.onOpenTask(item.nodeId) },
                        onDone = { actions.onDone(item.nodeId, it) },
                        onInProgress = { actions.onInProgress(item.nodeId, it) },
                    )

                    is DayItem.Event -> HappeningLine(
                        title = item.title.ifBlank { "Untitled" },
                        time = if (item.allDay) null else Clock.format(item.start.toLocalTime()),
                        ours = true,
                        onOpen = { actions.onOpenDay(line.section) },
                    )

                    is DayItem.Device -> HappeningLine(
                        title = item.title.ifBlank { "Untitled" },
                        time = if (item.allDay) null else Clock.format(item.start.toLocalTime()),
                        ours = false,
                        onOpen = { actions.onOpenDay(line.section) },
                    )
                }

                is PageLine.Loose -> TaskLine(
                    id = line.task.nodeId,
                    title = line.task.title.orEmpty(),
                    time = null,
                    done = false,
                    dress = dress[line.task.nodeId],
                    chips = chips[line.task.nodeId],
                    section = line.section,
                    timing = timing == line.task.nodeId,
                    carried = lifted?.nodeId == line.task.nodeId,
                    onOpen = { actions.onOpenTask(line.task.nodeId) },
                    onDone = { actions.onDone(line.task.nodeId, it) },
                    onInProgress = { actions.onInProgress(line.task.nodeId, it) },
                )

                // Drawn exactly as the task it is about to be, so the real row arriving in its
                // place moves nothing. The glyph does nothing yet — there is no task to finish.
                is PageLine.Written -> TaskLine(
                    id = "written-${line.line.key}",
                    title = line.line.title,
                    time = null,
                    done = false,
                    dress = null,
                    chips = null,
                    section = line.section,
                    timing = false,
                    carried = false,
                    onOpen = null,
                    onDone = {},
                )

                is PageLine.Blank -> BlankLine(highlight, labelNames) { actions.onWrite(it, line.section) }
            }
            }
        }
    }
    }
    dock.value?.let { d ->
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .background(Yantra.colors.page),
        ) {
            ie.shoonya.yantra.ui.components.CaptureSuggestions(
                text = d.field.text,
                caret = d.field.selection.start,
                labels = labelNames,
                modifier = Modifier.heightIn(min = DOCK_HEIGHT).padding(vertical = 4.dp),
                onPick = d.onPick,
            )
        }
    }
    }
}

/** The suggestion bar's height: a small chip and its padding. */
private val DOCK_HEIGHT = 52.dp

/** A blank line's half-typed `#`, handed up to the bar above the keyboard. */
private class SuggestDock(
    val owner: Any,
    val field: androidx.compose.ui.text.input.TextFieldValue,
    val onPick: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
)

private val LocalSuggestDock =
    androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<SuggestDock?>?> { null }

/**
 * A day: what it is called on the left, and its date on the right — the same two columns every
 * line under it keeps, with the words at one edge and where-or-when at the other.
 *
 * The name is how you would say it — Today, Tomorrow, Friday. **Today is large and every other day
 * is the size of a task**, set heavier. That difference is the point: a week of seven large names
 * is seven things shouting, and the only one you need to find without reading is today.
 *
 * Today is also [highlighted]: a highlighter drawn through the lower half of the word, as you
 * would on paper. It is the page's one mark of colour that is not a task's, and it replaces the
 * rule that used to sit under every day.
 *
 * No rule under anything. What separates one day from the next is the gap above its name.
 */
@Composable
private fun Head(
    name: String,
    date: String,
    first: Boolean,
    large: Boolean = false,
    highlighted: Boolean = false,
    landing: Boolean = false,
    past: Boolean = false,
    underWeek: Boolean = false,
) {
    val y = Yantra.colors
    Column(
        Modifier.fillMaxWidth().padding(
            start = PAGE_MARGIN,
            end = PAGE_MARGIN,
            // A name sits close to its own day and far from the one before, so the gap is what
            // groups a day and no line is needed to say so. The first day of a week sits closer
            // to the week's name than days sit to each other, for the same reason.
            top = when {
                first -> 8.dp
                underWeek -> 16.dp
                else -> 32.dp
            },
        ),
    ) {
        Heading(
            text = name,
            note = date,
            large = large,
            highlighted = highlighted,
            ink = when {
                landing -> y.accentText
                past -> y.textMuted
                else -> y.textPrimary
            },
        )
    }
}

/**
 * A week, above the days of it that are on the page: the landmark the scroll is read by.
 *
 * The weeks beside this one are called what anybody calls them — This week, Next week, Last week —
 * with their dates small at the far edge. A week further off has no [name], and is its dates,
 * large: "4 – 10 Jan". Counting weeks ("In 3 weeks") was tried and has to be worked back into a
 * date before it means anything, and the date was already on the line.
 *
 * It is always large, because it is only ever here when there is something under it.
 */
@Composable
private fun WeekLine(name: String?, span: String, first: Boolean) {
    // A week is a landmark like Today is: the same heading, with its dates at the far edge when
    // its name is a word and not the dates themselves.
    Heading(
        text = name ?: span,
        note = span.takeIf { name != null },
        large = true,
        modifier = Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = if (first) 8.dp else 48.dp),
    )
}

/**
 * One line of the page: a row as tall as a thumb needs, with nothing drawn under it.
 *
 * The line is *at least* [LINE_HEIGHT], not exactly it: at the largest system text size a title is
 * taller than 48dp allows, and a fixed row would cut it rather than grow.
 *
 * The content starts at the screen's own edge rather than at the margin, so the first thing on a
 * line — see [Lead] — can be a touch target as wide as the margin plus the glyph, which is what
 * makes a 22dp glyph a 58dp-wide thing to hit.
 */
@Composable
private fun Line(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = LINE_HEIGHT).padding(end = PAGE_MARGIN),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * The start of a line: the page margin and the glyph's column, as one box.
 *
 * Whatever sits in it is drawn at the margin, where every title's glyph is. The box itself runs
 * from the screen edge, so when it is a target it is one a thumb cannot miss.
 */
@Composable
private fun Lead(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .width(PAGE_MARGIN + GLYPH_COLUMN)
            .heightIn(min = LINE_HEIGHT)
            .padding(start = PAGE_MARGIN),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

/** The hour a thing is at: a number to be read off, set a little apart from the words. */
@Composable
private fun Hour(time: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        time,
        fontSize = YantraType.label,
        fontWeight = FontWeight.W600,
        color = color,
        maxLines = 1,
        modifier = modifier.padding(end = 8.dp),
    )
}

/**
 * A task on its line: the glyph, then the shared task row body (`TaskRowBody`) — the hour on the
 * title's first baseline, the title in up to two lines, and one line of chips led by the list.
 *
 * The glyph's margin-wide target, the band and the swipe stay here: a leftward drag must reach the
 * pager (it turns to the Lists side), which a list row's swipe would swallow.
 */
@Composable
private fun TaskLine(
    id: String,
    title: String,
    time: String?,
    done: Boolean,
    dress: RowDress?,
    /** Precomputed off the main thread by the view model; filtered here only by [section]. */
    chips: ie.shoonya.yantra.ui.components.RowMetaEntry?,
    /** The day heading this line sits under, or null for Someday. */
    section: LocalDate?,
    timing: Boolean,
    carried: Boolean,
    onOpen: (() -> Unit)?,
    onDone: (Boolean) -> Unit,
    /** Swiping the line right puts the task in progress, or takes it out — as on a list page. */
    onInProgress: ((Boolean) -> Unit)? = null,
) {
    val y = Yantra.colors
    // The one swipe-to-start (components/SwipeToStart.kt): rightward only — a leftward drag
    // reaches the page, where it turns to the Lists side — past 72dp to commit, the ring of the
    // glyph traced by the finger, handed over on commit. The row itself does not move.
    val swipeState = ie.shoonya.yantra.ui.components.rememberSwipeToStart(
        id, dress?.inProgress == true, { onInProgress?.invoke(it) },
    )
    val swipe = Modifier.swipeToStart(swipeState, enabled = onInProgress != null && !done)
    val going = dress?.inProgress == true && !done
    // The one in-progress wash, inset to the page margin less 10dp on both sides, following the
    // swipe as it grows in.
    val band = Modifier.startedWash(
        going,
        swipe = swipeState.progress,
        insetStart = PAGE_MARGIN - 10.dp,
        insetEnd = PAGE_MARGIN - 10.dp,
    )
    // A started task stands as tall as one on a list page, where its row carries a second line:
    // the band is the same size in both places, and the line opens up as the task is picked up.
    val tall by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (going) 64.dp else LINE_HEIGHT,
        animationSpec = tween(220),
        label = "inProgressHeight",
    )
    Line(
        Modifier
            .heightIn(min = tall)
            // Left faint where it was, so the page shows what was picked up and from where.
            .alpha(if (carried) 0.3f else 1f)
            .then(band)
            .then(swipe)
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
    ) {
        // A full-height target around a glyph drawn at its usual size. The glyph takes its own
        // taps; the margin around it forwards the ones that just miss.
        //
        // It also says the priority in words. The frame's colour is the only place priority shows
        // on this line, and a colour is not something a screen reader can read out.
        val priority = dress?.priority?.takeIf { !done }
        Lead(
            Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = if (done) "Mark not done" else "Mark done",
                ) { onDone(!done) }
                .semantics {
                    contentDescription = (if (done) "Done" else "Not done") +
                        (priority?.let { ", $it priority" } ?: "")
                },
        ) {
            // Priority draws the enclosure and nothing else; a done task has none left.
            ie.shoonya.yantra.ui.components.TaskGlyph(
                taskId = id,
                done = done,
                inProgress = dress?.inProgress == true,
                onDone = onDone,
                swipeProgress = swipeState.progress,
                priority = dress?.priority,
            )
        }
        // Two lines, and every title on the day starts on one edge. The first is the name alone.
        // The second leads with the hour — a word on another day, the square chip today, where it
        // needs you — then where the task lives. The hour used to stand before the name, which
        // pushed timed titles in from untimed ones and hung a wrapped title under itself.
        // The one line every task row has (rowMetaParts), read under this day's heading: a
        // date-only due on this day is the heading's to say, and a timed one says its time.
        val meta = remember(chips, section, done, timing) {
            chips?.let {
                ie.shoonya.yantra.ui.format.rowMetaParts(
                    it.task.copy(done = done),
                    ie.shoonya.yantra.ui.format.RowMetaContext(
                        today = LocalDate.now(),
                        now = java.time.LocalTime.now(),
                        listedUnder = section,
                        showDate = !timing,
                        timeOnLine = true,
                        me = it.me,
                    ),
                )
            }.orEmpty()
        }
        ie.shoonya.yantra.ui.components.TaskRowBody(
            taskId = id,
            title = androidx.compose.ui.text.AnnotatedString(title),
            style = androidx.compose.material3.LocalTextStyle.current.copy(
                fontSize = YantraType.row,
                color = if (done) y.textDim else y.textPrimary,
            ),
            done = done,
            meta = meta,
            // The name travels to the task's own page. Not from the faint copy a carried task
            // leaves behind: one task, one name in flight.
            travels = !carried,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            // A running clock takes the hour's place: while you are on a task, how long you have
            // been on it is the time that matters. Both on the title's first baseline.
            // Only a running clock stands before the name; an hour is on the line below, so every
            // title on the day starts on one edge, timed or not.
            lead = if (timing && !done) ({
                ElapsedSlot(id, Modifier.alignByBaseline().padding(end = 8.dp))
            }) else null,
        )
    }
}

/**
 * Something that happens rather than something to do: an event of yours, or a meeting of theirs.
 *
 * No glyph, because it has no done state — it happens; it is not finished. A small ring stands
 * where the glyph would be, so the words still start on the same edge, and that absence is what
 * tells it from a task at a glance.
 */
@Composable
private fun HappeningLine(title: String, time: String?, ours: Boolean, onOpen: () -> Unit) {
    val y = Yantra.colors
    Line(Modifier.clickable(onClick = onOpen)) {
        Lead {
            Box(Modifier.padding(start = 7.dp).size(8.dp).border(1.7.dp, y.textMuted, CircleShape))
        }
        if (time != null) Hour(time, y.textMuted)
        Text(
            title,
            fontSize = YantraType.row,
            // Quieter when it is somebody else's: nothing about it can be changed from here.
            color = if (ours) y.textPrimary else y.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * The empty line under a day. Tap it and write.
 *
 * It stays open after each line, because a plan is rarely one thing: you write Monday's three tasks
 * one under another, as you would on paper, and put the pen down when you are done — here, by
 * pressing done on an empty line.
 *
 * It says nothing until it has the caret. A hint printed on every empty line of the week would be
 * the same sentence on every day, on the one screen whose point is that it is mostly blank. What
 * it does have is a small plus where the glyph will be: with no rule drawn under it, an empty line
 * is otherwise empty space, and nothing about empty space says it can be written on.
 */
@Composable
private fun BlankLine(highlight: VisualTransformation, labelNames: List<String>, onWrite: (String) -> Unit) {
    val y = Yantra.colors
    var field by rememberSaveable(stateSaver = androidx.compose.ui.text.input.TextFieldValue.Saver) {
        mutableStateOf(androidx.compose.ui.text.input.TextFieldValue())
    }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val style = LocalTextStyle.current.copy(fontSize = YantraType.row, color = y.textPrimary)

    // A `#` being typed is offered its labels in the bar above the keyboard (Lines' dock).
    val dock = LocalSuggestDock.current
    val owner = remember { Any() }
    val drafting = focused && CaptureParse.labelDraft(field.text, field.selection.start) != null
    androidx.compose.runtime.SideEffect {
        if (dock != null) {
            if (drafting) dock.value = SuggestDock(owner, field) { field = it }
            else if (dock.value?.owner === owner) dock.value = null
        }
    }
    // The list gives up the bar's height when it appears; keep this line above it.
    LaunchedEffect(drafting) {
        if (drafting) {
            repeat(3) { withFrameNanos { } }
            bring.bringIntoView()
        }
    }
    androidx.compose.runtime.DisposableEffect(dock) {
        onDispose { if (dock?.value?.owner === owner) dock.value = null }
    }
    Line(
        Modifier
            .bringIntoViewRequester(bring)
            // The whole line takes the tap, the glyph's column included, so the caret is never a
            // matter of aim.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { requester.requestFocus() },
    ) {
        // The glyph the task is about to have while the line is being written on; until then, a
        // plus on the glyph's own centre.
        Lead {
            if (focused) {
                YantraIcon(YantraMark.Task, size = YantraIcons.Medium, tint = y.textDim.copy(alpha = 0.6f))
            } else {
                YantraIcon(YantraMark.Add, size = YantraIcons.Small, tint = y.textDim, modifier = Modifier.padding(start = 3.dp))
            }
        }
        BasicTextField(
            value = field,
            onValueChange = { field = it.copy(text = it.text.replace("\n", " ")) },
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(y.accent),
            visualTransformation = highlight,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (field.text.isBlank()) {
                        field = androidx.compose.ui.text.input.TextFieldValue()
                        focus.clearFocus()
                    } else {
                        onWrite(field.text)
                        field = androidx.compose.ui.text.input.TextFieldValue()
                        // The line just written pushes this one down a row. Follow it, or the
                        // second task of a run is typed behind the keyboard.
                        scope.launch {
                            repeat(2) { withFrameNanos { } }
                            bring.bringIntoView()
                        }
                    }
                },
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = LINE_HEIGHT)
                .focusRequester(requester)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "Write a task" }
                .testTag("weekWrite"),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = LINE_HEIGHT), contentAlignment = Alignment.CenterStart) {
                    if (field.text.isEmpty() && focused) {
                        Text("Write a task", style = style, color = y.textDim)
                    }
                    inner()
                }
            },
        )
    }

}
