package ie.shoonya.yantra.ui.focus

import androidx.compose.material3.MaterialTheme
import ie.shoonya.yantra.ui.components.IconKey
import ie.shoonya.yantra.ui.components.KeyFill
import ie.shoonya.yantra.ui.theme.YantraTextStyles
import androidx.compose.foundation.layout.heightIn
import ie.shoonya.yantra.ui.theme.label
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.data.db.FocusSessionEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.counts
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.data.label.LabelPalette
import ie.shoonya.yantra.domain.FocusTimer
import ie.shoonya.yantra.domain.TimingRequest
import ie.shoonya.yantra.domain.sessionClock
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.LocalCompletionTempo
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.components.SwitchHereDialog
import ie.shoonya.yantra.ui.components.TaskState
import ie.shoonya.yantra.ui.components.WhereMark
import ie.shoonya.yantra.ui.components.WordTabs
import ie.shoonya.yantra.ui.components.YantraCheckbox
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.format.Durations
import ie.shoonya.yantra.ui.components.isReducedMotion
import ie.shoonya.yantra.ui.components.rememberSettled
import ie.shoonya.yantra.ui.components.rememberTitleScroll
import ie.shoonya.yantra.ui.components.risesIn
import ie.shoonya.yantra.ui.components.swapThrough
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraMono
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DayStat(val date: LocalDate, val completed: Int, val totalSecs: Int)

/** One row of a breakdown — a task, a list, a workspace or a person, with what was given to it. */
data class GroupStat(
    val key: String,
    val title: String,
    val sessions: Int,
    val totalSecs: Int,
    /**
     * Where the task stands, for the rows that are tasks.
     *
     * The one thing a row of this page does not otherwise say. "19h 26m · 4 sessions" is a
     * measure of effort with no idea whether it landed, and the difference between hours that
     * finished something and hours that did not is the difference the page exists to show.
     *
     * Meaningless for a list or a workspace, which are sums over many tasks and have no state of
     * their own — those rows draw no glyph at all rather than an invented one.
     */
    val done: Boolean = false,
    val inProgress: Boolean = false,
    /** How many different tasks the time went to — what a workspace's or a person's row says. */
    val tasks: Int = 0,
    /** Where the row lives, said under it: a task's list, a list's workspace. Null where nothing needs saying. */
    val where: String? = null,
    /** The workspace [where] is in, for its colour — null when the row spans more than one. */
    val workspaceId: String? = null,
)

/**
 * The same time, cut several ways.
 *
 * Built from one pass over the same sessions, so they add up to each other: a task's hours are
 * inside its list's, and a list's are inside its workspace's. That only holds because a session is
 * attributed to exactly one of each — see [StatsViewModel.build].
 *
 * [people] is the exception, deliberately: it is cut from **everybody's** sessions in the window
 * (yours among them, as "You"), because the question it answers — who gave time to this — has no
 * answer inside your own log.
 */
data class Breakdown(
    val tasks: List<GroupStat> = emptyList(),
    val lists: List<GroupStat> = emptyList(),
    val workspaces: List<GroupStat> = emptyList(),
    /**
     * The tasks inside one list, and inside one workspace, keyed by that row's own key.
     *
     * A list row is a sum, and a sum you cannot open is a dead end — "September Tasks, 19h" invites
     * exactly one question, which is *on what*. Cut here rather than fetched on demand: it is the
     * same sessions grouped one level finer, so computing it costs a pass over a list already in
     * memory and saves the page a round trip at the moment of the tap.
     */
    val tasksInList: Map<String, List<GroupStat>> = emptyMap(),
    val tasksInWorkspace: Map<String, List<GroupStat>> = emptyMap(),
    val people: List<GroupStat> = emptyList(),
    val tasksByPerson: Map<String, List<GroupStat>> = emptyMap(),
    /** Your time in the window, all of it — not the sum of the rows, which stop at eight. */
    val secs: Int = 0,
    val count: Int = 0,
    /** How many different tasks that time went to. */
    val taskCount: Int = 0,
) {
    val isEmpty: Boolean get() = count == 0

    fun of(cut: Cut): List<GroupStat> = when (cut) {
        Cut.TASKS -> tasks
        Cut.LISTS -> lists
        Cut.WORKSPACES -> workspaces
        Cut.PEOPLE -> people
    }

    /** The tasks behind one row of [cut], or empty where that row is not something you can open. */
    fun inside(cut: Cut, key: String): List<GroupStat> = when (cut) {
        Cut.TASKS -> emptyList()
        Cut.LISTS -> tasksInList[key].orEmpty()
        Cut.WORKSPACES -> tasksInWorkspace[key].orEmpty()
        Cut.PEOPLE -> tasksByPerson[key].orEmpty()
    }
}

/** Which way the breakdown is cut. The label is the word you press. */
enum class Cut(val label: String) {
    TASKS("Tasks"), LISTS("Lists"), WORKSPACES("Workspaces"),
    /** Only offered once somebody other than you is in the log — see [Stats.others]. */
    PEOPLE("People"),
}

/** How far back the page reaches. */
enum class Span(val label: String) { WEEK("This week"), ALL_TIME("All time") }

data class Stats(
    val todaySecs: Int = 0,
    val todayCount: Int = 0,
    val weekSecs: Int = 0,
    val weekCount: Int = 0,
    val days: List<DayStat> = emptyList(),
    val week: Breakdown = Breakdown(),
    val allTime: Breakdown = Breakdown(),
    /**
     * Whether anybody but you has a session in the log. A People cut with only "You" in it says
     * nothing the headline does not, so the word is not offered until there is somebody else.
     */
    val others: Boolean = false,
) {
    fun breakdown(span: Span): Breakdown = when (span) {
        Span.WEEK -> week
        Span.ALL_TIME -> allTime
    }
}

/**
 * The two facts the mark beside the headline draws: how much of the week you showed up for, and
 * how much you did today.
 *
 * Derived from [Stats] rather than queried again, and that is the whole point of it being a data
 * class with no logic of its own. The window (seven days including today) and the rule for which
 * sessions count (see `counts`) are already settled once in [StatsViewModel.build], and the words
 * beside the mark read the same answers. A second query here could drift from the numbers printed
 * a thumb's width away, and nothing on screen would reveal which one was lying.
 */
data class WeekReview(
    /** Days in the window with anything on them — one trikona each. */
    val activeDays: Int = 0,
    /** Sessions today — one ring each. */
    val todayCount: Int = 0,
) {
    val isEmpty: Boolean get() = activeDays == 0

    /**
     * The review in the shape [strataMarks] reads: one trikona per active day, then today's rings
     * after the last of them. A day with no rings of its own is a zero here, which is what puts
     * the trikonas next to each other.
     *
     * **Not the week's full per-day counts**, which is the other reading of a weekly review and was
     * built first. The strata band is 4.4 units of a 28-unit design space, so fifteen rings — an
     * ordinary week once every task's sessions are pooled — sit 0.31u apart against a 0.16u stroke
     * and read as one moiré disc. A mark you cannot count is not a mark, and counting them is the
     * glyph's whole claim. A lifetime's counts, for "All time", would be that many times worse,
     * which is why the mark draws this same review under both periods.
     *
     * The cost is accepted rather than hidden: several trikonas in a row open nothing, where the
     * grammar says a trikona opens a day, and the week's earlier sessions are not drawn. What is
     * bought is that both numbers stay legible — today's count is bounded by a day, the trikonas by
     * seven — and the words beside the mark say the rest.
     */
    val strataDayCounts: List<Int> get() =
        if (activeDays == 0) emptyList() else List(activeDays - 1) { 0 } + todayCount
}

/** [WeekReview] read straight off the page's own numbers. */
fun weekReview(stats: Stats): WeekReview = WeekReview(
    activeDays = stats.days.count { it.completed > 0 },
    todayCount = stats.todayCount,
)

class StatsViewModel(private val container: AppContainer) : ViewModel() {

    /** Each task's row facts (the shared feed), for a task row's line — looked up, never queried. */
    val rowMeta = ie.shoonya.yantra.ui.components.rowMetaFeed(container)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** The live session, so the mark on this page can sweep it. */
    val timer = container.timer

    /**
     * The play key on a task row.
     *
     * The same one button the now player has, and deliberately the same request object: starting a
     * clock on a task while another is running is a decision someone has to make, and it is made in
     * one place so that every surface asks it the same way.
     */
    val timing = TimingRequest(container.running)

    fun startFocus(nodeId: String, title: String) {
        viewModelScope.launch { timing.toggle(nodeId, title) }
    }

    /**
     * History screens = plain queries over focus_session (per-task, per-day, totals).
     *
     * Read from the whole log, and everything but the People cut is narrowed to yours: Stats is
     * about your time, and a task's own total, on its page, is everybody's. Null until the log has
     * been read once, so the page says nothing rather than "nothing yet" for the frames before it
     * knows.
     */
    val stats: StateFlow<Stats?> = container.focus.all()
        .map { sessions -> build(sessions) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private suspend fun build(sessions: List<FocusSessionEntity>): Stats {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        fun dayOf(s: FocusSessionEntity): LocalDate =
            Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate()

        // The sessions that count — see `counts`, which is the one place that rule lives.
        //
        // This used to filter on `endedAt` and then on `actualSecs`, which caught the in-flight
        // session and missed the mis-tap: a day of four accidental taps read as four sessions here,
        // and the seconds they logged went into the totals beside them. Interruptions still count,
        // which is the older half of the same rule — the ledger measures time given, not whether
        // the session behaved.
        val everyone = sessions.filter { it.counts }
        val mineOf = HashMap<String, Boolean>()
        everyone.forEach { mineOf[it.id] = container.focus.isMine(it) }
        val counted = everyone.filter { mineOf[it.id] == true }
        val todaySessions = counted.filter { dayOf(it) == today }
        val weekStart = today.minusDays(6)

        val days = (0..6).map { offset ->
            val date = today.minusDays((6 - offset).toLong())
            val daySessions = counted.filter { dayOf(it) == date }
            DayStat(date, daySessions.size, daySessions.sumOf { it.actualSecs ?: 0 })
        }

        val weekCounted = counted.filter { dayOf(it) >= weekStart }
        val everyoneWeek = everyone.filter { dayOf(it) >= weekStart }

        // Every distinct task that was focused, resolved once. A session names a node; the row a
        // breakdown wants is that node's title, the list the work sits in, and the repository it
        // came from. Two windows are cut from the same sessions, so resolving per window would ask
        // the same questions twice for no new answer.
        val ids = everyone.map { it.nodeId }.distinct()
        val taskOf = HashMap<String, Pair<String, String>>()
        val stateOf = HashMap<String, Pair<Boolean, Boolean>>()
        val listOf = HashMap<String, Pair<String, String>?>()
        ids.forEach { id ->
            val node = container.nodes.byId(id)
            taskOf[id] = id to Links.plain(node?.title.orEmpty()).ifBlank { "Untitled task" }
            stateOf[id] = (node?.done ?: false) to (node?.inProgress ?: false)
            // The *nearest* list above the task, not the top of the chain. A subtask three deep
            // still belongs to the list its ancestor sits on, and that is the list you would say it
            // was work on. `ancestors` reads root → parent, so the nearest one is the last match.
            listOf[id] = container.nodes.ancestors(id)
                .lastOrNull { it.type == NodeType.LIST }
                ?.let { it.id to Links.plain(it.title.orEmpty()).ifBlank { "Untitled list" } }
        }
        // Personal is **not** in the registry — the comment here used to say it was, which is the
        // belief this whole class of bug is made of. The registry lists linked repositories; the
        // container is what knows the local workspace exists. The empty id is Personal's, and is
        // also what a session written before workspaces existed carries.
        val wsNames = container.openWorkspaces().associate { it.id to it.name }
        // Said under a row only while more than one is open — the app's rule for the workspace's
        // name and colour alike: a place that is always the same place is not worth a word.
        val shownWs = container.workspaceNames()

        // Where a task is: its list, or failing that its workspace when that is worth saying.
        val taskWhere: (List<FocusSessionEntity>) -> String? = { rows ->
            rows.firstOrNull()?.let { s -> listOf[s.nodeId]?.second ?: shownWs[s.workspaceId] }
        }
        val listWhere: (List<FocusSessionEntity>) -> String? = { rows ->
            rows.firstOrNull()?.let { shownWs[it.workspaceId] }
        }

        fun tasksIn(rows: List<FocusSessionEntity>) = rollup(rows, stateOf, taskWhere) { taskOf[it.nodeId] }

        fun cuts(rows: List<FocusSessionEntity>, all: List<FocusSessionEntity>) = Breakdown(
            tasks = tasksIn(rows),
            lists = rollup(rows, where = listWhere) { listOf[it.nodeId] },
            // A task with no list above it is not counted into any list, deliberately: inventing a
            // bucket for it would make the lists add up to more than the workspace they are in.
            workspaces = rollup(rows) { it.workspaceId to (wsNames[it.workspaceId] ?: "Workspace") },
            tasksInList = rows.groupBy { listOf[it.nodeId]?.first }
                .filterKeys { it != null }
                .map { (id, inList) -> id!! to tasksIn(inList) }
                .toMap(),
            tasksInWorkspace = rows.groupBy { it.workspaceId }
                .mapValues { (_, inWs) -> tasksIn(inWs) },
            // You are one person among the rest here, under the one name that never needs a login.
            people = rollup(all) { personOf(it, mineOf[it.id] == true) },
            tasksByPerson = all.groupBy { personOf(it, mineOf[it.id] == true).first }
                .mapValues { (_, theirs) -> tasksIn(theirs) },
            secs = rows.sumOf { it.actualSecs ?: 0 },
            count = rows.size,
            taskCount = rows.map { it.nodeId }.distinct().size,
        )

        return Stats(
            todaySecs = todaySessions.sumOf { it.actualSecs ?: 0 },
            todayCount = todaySessions.size,
            weekSecs = weekCounted.sumOf { it.actualSecs ?: 0 },
            weekCount = weekCounted.size,
            days = days,
            week = cuts(weekCounted, everyoneWeek),
            allTime = cuts(counted, everyone),
            others = everyone.any { mineOf[it.id] != true },
        )
    }
}

/** Who a session was, as a row's key and name. Logins compare without case, as `isMine` does. */
private fun personOf(s: FocusSessionEntity, mine: Boolean): Pair<String, String> =
    if (mine || s.by == null) "" to "You" else s.by.lowercase() to "@${s.by}"

/**
 * Sessions grouped by whatever [key] names them, ranked by time given.
 *
 * Ranked by seconds rather than by session count, because a count stopped measuring anything the
 * moment an open stopwatch existed — three four-minute sessions would outrank one deliberate
 * ninety-minute block. The count still rides along, since it is the other half of the same story.
 *
 * A null key drops the row rather than bucketing it under "other". A task with no list above it
 * belongs to no list, and inventing somewhere to put it would make the lists sum to more than the
 * workspace containing them.
 */
private fun rollup(
    rows: List<FocusSessionEntity>,
    state: Map<String, Pair<Boolean, Boolean>> = emptyMap(),
    where: (List<FocusSessionEntity>) -> String? = { null },
    key: (FocusSessionEntity) -> Pair<String, String>?,
): List<GroupStat> =
    rows.mapNotNull { s -> key(s)?.let { it to s } }
        .groupBy({ it.first }, { it.second })
        .map { (id, list) ->
            val (done, running) = state[id.first] ?: (false to false)
            GroupStat(
                id.first, id.second, list.size, list.sumOf { it.actualSecs ?: 0 },
                done = done, inProgress = running,
                tasks = list.map { it.nodeId }.distinct().size,
                where = where(list),
                workspaceId = list.map { it.workspaceId }.distinct().singleOrNull(),
            )
        }
        .sortedByDescending { it.totalSecs }
        .take(8)

/** What the breakdown section is showing: keyed by the first three, carrying the opened row's name. */
private data class BreakdownView(val cut: Cut, val span: Span, val openedKey: String?, val openedTitle: String?)

private fun plural(n: Int, one: String) = "$n $one${if (n == 1) "" else "s"}"

@Composable
fun StatsScreen(nav: NavHostController) {
    val vm: StatsViewModel = viewModel { StatsViewModel(container()) }
    val rowMeta by vm.rowMeta.collectAsStateWithLifecycle()
    val statsRead by vm.stats.collectAsStateWithLifecycle()
    val loaded = statsRead != null
    val stats = statsRead ?: Stats()
    // The session with its clock taken out: whether one runs, on what, paused or not — never how
    // far it has got. Collected whole, the tick recomposed this entire page, every row of the
    // breakdown with it, once a second for as long as a session ran. The two things that do move
    // (the mark's arc and the clock line) read the timer themselves, in leaves of their own.
    val liveFirst = remember(vm.timer) { vm.timer.state.value?.stilled() }
    val live by remember(vm.timer) {
        vm.timer.state.map { it?.stilled() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = liveFirst)
    val y = Yantra.colors
    val review = weekReview(stats)

    // The period you picked, or none yet. Unpicked, the page opens on the week — unless the week is
    // empty and there is a history, when it opens on that history rather than leading with an
    // absence. "Nothing yet this week" is still said, in the quiet line under the headline.
    var spanPick by rememberSaveable { mutableStateOf<Span?>(null) }
    val span = spanPick ?: if (stats.week.isEmpty && !stats.allTime.isEmpty) Span.ALL_TIME else Span.WEEK
    val cutsOffered = Cut.entries.filter { it != Cut.PEOPLE || stats.others }
    var cutPick by rememberSaveable { mutableStateOf(Cut.TASKS) }
    val cut = if (cutPick in cutsOffered) cutPick else Cut.TASKS
    /** The list, workspace or person whose tasks are being shown, if a row has been opened. */
    var openedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var openedTitle by rememberSaveable { mutableStateOf<String?>(null) }

    // Starting a clock here can find one already running elsewhere, and that is a question rather
    // than something to do quietly — the ledger would otherwise gain an interruption nobody chose.
    val occupied by vm.timing.occupied.collectAsStateWithLifecycle()
    occupied?.let {
        SwitchHereDialog(
            runningTitle = it.byTitle,
            onConfirm = { vm.timing.confirm() },
            onDismiss = { vm.timing.dismiss() },
        )
    }

    val app = appContainer()
    val hues = remember { app.workspaceColours() }
    fun hueOf(workspaceId: String?): Color? = workspaceId?.let { hues[it] }
        ?.let { LabelPalette.byName(it) }
        ?.let { y.label(it.light) }

    val nothingEver = loaded && stats.allTime.isEmpty
    val settled = rememberSettled(loaded)

    Column(
        Modifier
            .fillMaxSize()
            .background(y.page)
            .statusBarsPadding(),
    ) {
        val list = rememberLazyListState()
        // The headline is this page's large title: once it has gone under the bar, the bar names
        // the page. Item 1, after the period words.
        val titleScroll = rememberTitleScroll(list, titleIndex = 1)
        PageHeader("Focus", onBack = { nav.popBackStack() }, collapsed = nothingEver || titleScroll.past, largeTitle = false)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            // No bottom bar here to clear the navigation bar, so the list does it itself: content
            // still draws behind the bar, but the last row comes to rest above it.
            contentPadding = PaddingValues(
                start = PAGE_MARGIN,
                end = PAGE_MARGIN,
                top = 0.dp,
                bottom = 8.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            // Nothing until the log is read: every sentence on this page is about your history, and
            // it must not be said before the history has been looked at.
            if (!loaded) return@LazyColumn
            if (nothingEver) {
                item(key = "empty") { NoFocusYet(Modifier.then(if (settled) arrives() else Modifier)) }
                return@LazyColumn
            }
            item(key = "period") {
                WordTabs(
                    options = Span.entries.map { it.label },
                    selected = Span.entries.indexOf(span),
                    onSelect = { spanPick = Span.entries[it]; openedKey = null; openedTitle = null },
                    // The words carry their own 10dp of press; pulled back so the first one's
                    // letters stand on the page margin, over the headline's.
                    modifier = Modifier.offset(x = (-10).dp).then(if (settled) arrives() else Modifier),
                )
            }
            item(key = "hero") {
                Hero(
                    span = span,
                    stats = stats,
                    review = review,
                    live = live,
                    ticking = vm.timer.state,
                    onOpenLive = if (live != null) ({ nav.navigate(Routes.FOCUS_CURRENT) }) else null,
                    modifier = Modifier
                        .then(titleScroll.measure)
                        .then(if (settled) arrives() else Modifier),
                )
            }
            // An empty week has nothing to cut: the headline has already said so, once.
            if (stats.breakdown(span).isEmpty) return@LazyColumn
            item(key = "cuts") {
                WordTabs(
                    options = cutsOffered.map { it.label },
                    selected = cutsOffered.indexOf(cut),
                    // Changing the cut leaves whatever was open behind. A list you had opened is
                    // not a thing the Workspaces word can still be showing you.
                    onSelect = { cutPick = cutsOffered[it]; openedKey = null; openedTitle = null },
                    modifier = Modifier
                        .offset(x = (-10).dp)
                        .padding(top = YantraSpace.m)
                        .then(if (settled) arrives() else Modifier),
                )
            }
            // One section, and opening a row swaps it whole: the peers go, then the tasks inside
            // come up under a way back, and its height springs between the two. Changing the cut
            // or the period is the same kind of swap.
            item(key = "breakdown") {
                AnimatedContent(
                    targetState = BreakdownView(cut, span, openedKey, openedTitle),
                    contentKey = { Triple(it.cut, it.span, it.openedKey) },
                    transitionSpec = { swapThrough(rise = 12) },
                    label = "breakdown",
                    modifier = if (settled) arrives() else Modifier,
                ) { view ->
                    val breakdown = stats.breakdown(view.span)
                    // Opened, the section shows the tasks inside that row instead of the row's
                    // peers. Same rows, one level down — so there is nothing new to learn and no
                    // screen to go to for a question the page already has the answer to.
                    val opened = view.openedKey?.let { breakdown.inside(view.cut, it) }.orEmpty()
                    val showing = if (view.openedKey != null) opened else breakdown.of(view.cut)
                    val top = showing.maxOfOrNull { it.totalSecs }?.coerceAtLeast(1) ?: 1
                    Column(Modifier.fillMaxWidth().padding(top = YantraSpace.xs)) {
                        if (view.openedKey != null) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(YantraRadius.control))
                                    .clickable { openedKey = null; openedTitle = null }
                                    // A row's height (design-system C15).
                                    .heightIn(min = 48.dp)
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // A way back is not effort of yours, so it is not the accent.
                                YantraIcon(YantraMark.Back, tint = y.textMuted, contentDescription = "Back to all ${view.cut.label.lowercase()}")
                                Text(
                                    view.openedTitle.orEmpty(),
                                    fontSize = YantraType.meta,
                                    fontWeight = FontWeight.W700,
                                    color = y.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                        if (showing.isEmpty()) {
                            Text(
                                if (view.openedKey != null) "Nothing focused here in this period."
                                else "Nothing to show here yet.",
                                fontSize = YantraType.meta,
                                color = y.textMuted,
                                modifier = Modifier.padding(top = 18.dp),
                            )
                        } else {
                            showing.forEach { row ->
                                key(row.key) {
                                    // Inside an opened list, workspace or person, every row is a
                                    // task again — so it opens and starts exactly as Tasks does.
                                    val isTask = view.cut == Cut.TASKS || view.openedKey != null
                                    val note = buildString {
                                        append(plural(row.sessions, "session"))
                                        if (!isTask && row.where == null) append(" · ").append(plural(row.tasks, "task"))
                                    }
                                    BreakdownRow(
                                        row = row,
                                        meta = if (isTask) rowMeta[row.key] else null,
                                        share = row.totalSecs.toFloat() / top,
                                        note = note,
                                        hue = hueOf(row.workspaceId),
                                        isTask = isTask,
                                        onOpen = {
                                            if (isTask) nav.navigate(Routes.focus(row.key))
                                            else { openedKey = row.key; openedTitle = row.title }
                                        },
                                        onPlay = if (isTask) ({ vm.startFocus(row.key, row.title) }) else null,
                                        running = live?.nodeId == row.key,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/**
 * The size of the headline's digits. Outside the type ramp on purpose, like the wordmark: it is
 * the one number this page exists to show, and nothing else in the app is set against it.
 */
private val FIGURE = 60.sp

/** The headline's units ("h", "m") — half the digits, in the quiet ink, so the number leads. */
private val FIGURE_UNIT = 28.sp

/**
 * The headline: one number — the time you gave in the period — with the mark beside it, and under
 * it the rest of what used to be four cells of a grid, said as words.
 *
 *  - line one: sessions and tasks in the period
 *  - line two: the rhythm (days of the last seven you focused, and how deep a working day went) —
 *    or, under All time, the week in brief; or "Nothing yet this week"
 *  - line three, only when there is one: today's sessions
 *  - and, while a clock runs, the running session — its clock in the accent, the one number on the
 *    page that is being watched rather than reported
 *
 * The mark draws the same review under both periods — see [WeekReview.strataDayCounts]. It stays
 * put while the words beside it swap, which is why it sits outside the swap.
 */
@Composable
private fun Hero(
    span: Span,
    stats: Stats,
    review: WeekReview,
    /** Tick-free: see StatsScreen. */
    live: FocusTimer.State?,
    /** The timer itself, for the two leaves that show how far the session has got. */
    ticking: StateFlow<FocusTimer.State?>,
    onOpenLive: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    val context = LocalContext.current
    val reduced = remember { isReducedMotion(context) }

    Column(modifier.fillMaxWidth().padding(top = YantraSpace.s, bottom = YantraSpace.group)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(
                targetState = span,
                transitionSpec = { swapThrough(rise = 8) },
                label = "heroFigure",
                modifier = Modifier.weight(1f),
            ) { s ->
                val b = stats.breakdown(s)
                Figure(b.secs, s)
            }
            Spacer(Modifier.width(YantraSpace.m))
            HeroMark(ticking, review, reduced, onOpenLive)
        }
        AnimatedContent(
            targetState = span,
            transitionSpec = { swapThrough(rise = 8) },
            label = "heroWords",
        ) { s -> HeroWords(s, stats, review) }
        // A session starting or ending swaps its line: out, then in.
        AnimatedContent(
            targetState = live,
            contentKey = { it != null },
            transitionSpec = { swapThrough(rise = 8) },
            label = "statsLive",
        ) { running ->
            if (running != null) {
                Row(
                    Modifier
                        .padding(top = YantraSpace.s)
                        .clip(RoundedCornerShape(YantraRadius.control))
                        .then(if (onOpenLive != null) Modifier.clickable(onClickLabel = "Open the running session", onClick = onOpenLive) else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatsLiveClock(ticking)
                    Text(
                        " · " + Links.plain(running.nodeTitle).ifBlank { "Untitled task" },
                        fontSize = YantraType.meta,
                        color = y.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Spacer(Modifier.height(0.dp))
            }
        }
    }
}

/** "4h 37m", the digits large and the units small. */
@Composable
private fun Figure(secs: Int, span: Span) {
    val y = Yantra.colors
    // Under a minute reads as minutes too: a headline "0s" or "42s" is a stopwatch, not a week.
    // Past a hundred hours the minutes go: "123h" beside the mark fits a phone, "123h 45m" did not.
    val text = when {
        secs < 60 -> "0m"
        secs >= 100 * 3600 -> "${secs / 3600}h"
        else -> Durations.short(secs / 60)
    }
    val spoken = if (secs >= 100 * 3600) Durations.spoken(secs / 3600 * 60L) else Durations.spoken(secs / 60L)
    Text(
        buildAnnotatedString {
            text.forEach { c ->
                if (c.isDigit()) append(c)
                else withStyle(SpanStyle(fontSize = FIGURE_UNIT, fontWeight = FontWeight.W700, color = y.textMuted, letterSpacing = 0.sp)) {
                    // The gap between "4h" and "37m" belongs to the unit's size, not the digits'.
                    append(c)
                }
            }
        },
        fontFamily = YantraDisplay,
        fontSize = FIGURE,
        fontWeight = FontWeight.W800,
        letterSpacing = (-2).sp,
        color = y.textPrimary,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        maxLines = 1,
        modifier = Modifier.semantics {
            contentDescription = "$spoken of focus " + if (span == Span.WEEK) "this week" else "in all"
        },
    )
}

@Composable
private fun HeroWords(span: Span, stats: Stats, review: WeekReview) {
    val y = Yantra.colors
    val b = stats.breakdown(span)
    val lines = buildList {
        if (b.isEmpty) {
            add("Nothing yet this week")
        } else {
            add("${plural(b.count, "session")} · ${plural(b.taskCount, "task")}")
            when {
                span == Span.WEEK -> {
                    // Per day *worked*, not per day of the week. Dividing by seven drags a good
                    // three-day week below a thin seven-day one; this says how deep a working day
                    // goes, which nothing else here can be read for.
                    val perDay = stats.weekCount.toFloat() / review.activeDays.coerceAtLeast(1)
                    val depth = if (perDay % 1f == 0f) perDay.toInt().toString() else "%.1f".format(perDay)
                    add("Focused ${review.activeDays} of the last 7 days · $depth a day")
                }
                review.isEmpty -> add("Nothing yet this week")
                else -> add("This week ${Durations.ofSeconds(stats.weekSecs)} · focused ${review.activeDays} of 7 days")
            }
        }
        if (stats.todayCount > 0) add("${plural(stats.todayCount, "session")} today · ${Durations.ofSeconds(stats.todaySecs)}")
    }
    Column(Modifier.padding(top = YantraSpace.xs)) {
        lines.forEachIndexed { i, line ->
            Text(
                line,
                fontSize = YantraType.meta,
                fontWeight = FontWeight.W500,
                // The first line is the headline's own unit; the rest are context, a shade quieter.
                color = if (i == 0) y.textSecondary else y.textMuted,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = if (i == 0) 0.dp else 2.dp),
            )
        }
    }
}

/**
 * No focus, ever. Said once and calmly, with the mark at rest — the gate and the bindu and nothing
 * between them, which is exactly what an empty history looks like in its own grammar.
 */
@Composable
private fun NoFocusYet(modifier: Modifier = Modifier) {
    val y = Yantra.colors
    Column(
        modifier.risesIn().fillMaxWidth().padding(top = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        YantraFocusGlyph(
            dayCounts = emptyList(),
            sessionProgress = null,
            onBreak = false,
            darkTheme = y.isDark,
            reducedMotion = true,
            modifier = Modifier.size(112.dp).semantics { contentDescription = "No focus yet" },
        )
        Text(
            "No focus yet",
            style = YantraTextStyles.title,
            color = y.textPrimary,
            modifier = Modifier.padding(top = YantraSpace.l),
        )
        Text(
            "Start the clock on any task and the time gathers here.",
            fontSize = YantraType.body,
            color = y.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = YantraSpace.xs),
        )
    }
}

/**
 * One line of a breakdown: its name and time, how many sessions and where it lives, and under it
 * a bar of its share of the leader's time — the accent, held back, because it is your effort and
 * not an alarm. No track: the empty part of a bar is not a thing.
 */
@Composable
private fun BreakdownRow(
    row: GroupStat,
    /** A task's row facts; its line here is a record's — the list and tags only. */
    meta: ie.shoonya.yantra.ui.components.RowMetaEntry?,
    share: Float,
    note: String,
    hue: Color?,
    isTask: Boolean,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
    running: Boolean,
) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(YantraRadius.panel))
            .clickable(onClickLabel = if (isTask) "Open focus" else "Show its tasks", onClick = onOpen)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The task's own glyph, in its real state — open, on the go, or done. A list, a workspace
        // or a person has no state to show, so it shows nothing rather than an ornament.
        if (isTask) {
            // The one task glyph, at the dense size (RowDensity.Compact, 20dp). Read-only here.
            ie.shoonya.yantra.ui.components.TaskGlyph(
                taskId = row.key,
                done = row.done,
                inProgress = row.inProgress,
                onDone = {},
                swipeProgress = { 0f },
                priority = null,
                density = ie.shoonya.yantra.ui.components.RowDensity.Compact,
            )
            Spacer(Modifier.width(YantraSpace.m))
        }
        Column(Modifier.weight(1f)) {
            val titleStyle = MaterialTheme.typography.bodyLarge.copy(color = y.textPrimary)
            val duration: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                Text(
                    Durations.ofSeconds(row.totalSecs),
                    fontSize = YantraType.row,
                    fontWeight = FontWeight.W600,
                    color = y.textPrimary,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    modifier = Modifier.padding(start = YantraSpace.m),
                )
            }
            if (isTask) {
                // A task's title is the one task row's ([RowDensity.Compact]: one line, no meta line).
                ie.shoonya.yantra.ui.components.TaskRowBody(
                    taskId = row.key,
                    title = androidx.compose.ui.text.AnnotatedString(row.title),
                    style = titleStyle,
                    done = row.done,
                    travels = false,
                    density = ie.shoonya.yantra.ui.components.RowDensity.Compact,
                    trailing = duration,
                )
            } else {
                // A list, a workspace or a person: not a task, so the same type without a glyph.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        row.title,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    duration()
                }
            }
            // A task's line, read as history: where it lives and what it is about, and nothing that
            // asks — Stats is a record (RowMetaContext.history).
            val parts = androidx.compose.runtime.remember(meta) {
                meta?.let {
                    ie.shoonya.yantra.ui.format.rowMetaParts(
                        it.task,
                        ie.shoonya.yantra.ui.format.RowMetaContext(today = java.time.LocalDate.now(), history = true),
                    )
                }
            }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    note + if (if (parts != null) parts.isNotEmpty() else row.where != null) " · " else "",
                    fontSize = YantraType.meta,
                    color = y.textMuted,
                    maxLines = 1,
                )
                if (parts != null) {
                    ie.shoonya.yantra.ui.components.MetaLine(parts, Modifier.weight(1f, fill = false))
                } else if (row.where != null) {
                    WhereMark(list = row.where, workspace = hue, modifier = Modifier.weight(1f, fill = false))
                }
            }
            ShareBar(share, Modifier.padding(top = YantraSpace.s))
        }
        if (onPlay != null) {
            // Its own target, and a real one: 48dp of tappable circle inside a row that also opens.
            // A play key you have to aim at is a play key that starts the wrong task.
            IconKey(
                if (running) YantraMark.Stop else YantraMark.Play,
                contentDescription = if (running) "Stop the clock on ${row.title}" else "Start the clock on ${row.title}",
                onClick = onPlay,
                modifier = Modifier.padding(start = YantraSpace.xs),
                fill = if (running) KeyFill.Accent else KeyFill.None,
                drawn = 48.dp,
                tint = if (running) y.accent else y.textMuted,
            )
        }
    }
}

/** A row's share of the leader, drawn once: it grows to its length as the row arrives. */
@Composable
private fun ShareBar(share: Float, modifier: Modifier = Modifier) {
    val y = Yantra.colors
    val context = LocalContext.current
    val reduced = remember { isReducedMotion(context) }
    // Never quite nothing: a row that is on the list gave something, and a bar of zero says it did not.
    val target = share.coerceIn(0.02f, 1f)
    val grown = remember { Animatable(if (reduced) target else 0f) }
    LaunchedEffect(target) {
        if (reduced) grown.snapTo(target)
        else grown.animateTo(target, tween(220, easing = LinearOutSlowInEasing))
    }
    val ink = y.accent.copy(alpha = 0.45f)
    Canvas(modifier.fillMaxWidth().height(4.dp)) {
        val h = size.height
        val end = (size.width * grown.value - h / 2).coerceAtLeast(h / 2)
        drawLine(ink, Offset(h / 2, h / 2), Offset(end, h / 2), strokeWidth = h, cap = StrokeCap.Round)
    }
}

/**
 * The hero's mark, with the running session's arc. Its own composable, reading the timer itself, so
 * the tick — and every frame of the arc's 400 ms ease after each tick — recomposes the mark alone
 * rather than the headline and the page around it.
 */
@Composable
private fun HeroMark(
    ticking: StateFlow<FocusTimer.State?>,
    review: WeekReview,
    reduced: Boolean,
    onOpenLive: (() -> Unit)?,
) {
    val y = Yantra.colors
    // The one thing in this app allowed to move at rest, and only while a session is
    // actually running. An open session has nowhere to arrive, so its arc fills over an
    // hour purely to mark passing time — the reading the active timer uses.
    val live by ticking.collectAsStateWithLifecycle()
    val elapsed = live?.let {
        if (it.isOpen) it.elapsedSecs / 3600f
        else if (it.plannedSecs == 0) 0f
        else (it.plannedSecs - it.remainingSecs).toFloat() / it.plannedSecs
    }
    val progress by animateFloatAsState(
        (elapsed ?: 0f).coerceIn(0f, 1f), tween(400), label = "sessionArc",
    )
    YantraFocusGlyph(
        dayCounts = review.strataDayCounts,
        sessionProgress = if (live != null) progress else null,
        onBreak = false,
        darkTheme = y.isDark,
        reducedMotion = reduced,
        // No haptic: a thud is the reward for depositing a session, and nothing is
        // deposited by opening a screen.
        // 128, not 96: the mark is the page's picture of the week, and at 96 its triangles
        // and session rings were too fine to count at a glance.
        modifier = Modifier
            .size(128.dp)
            .semantics {
                contentDescription = if (review.isEmpty) "No focus in the last 7 days"
                else "Focused on ${review.activeDays} of the last 7 days, " +
                    "${plural(review.todayCount, "session")} today"
            }
            .then(
                if (onOpenLive == null) Modifier
                else Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    // No ripple. The mark is a drawing, and a rectangle of ink flashing
                    // behind a gated square reads as a second, wrong shape.
                    indication = null,
                    onClickLabel = "Open the running session",
                    onClick = onOpenLive,
                )
            ),
    )
}

/**
 * The running session's clock on the hero's live line — the one Text there that changes every
 * second, so the only thing the tick recomposes. Holds its last reading while the line fades out
 * after the session ends, rather than flashing to nothing on the way out.
 */
@Composable
private fun StatsLiveClock(ticking: StateFlow<FocusTimer.State?>) {
    val y = Yantra.colors
    val secs by remember(ticking) { ticking.map { it?.readingSecs }.filterNotNull() }
        .collectAsStateWithLifecycle(initialValue = ticking.value?.readingSecs ?: 0)
    Text(
        sessionClock(secs),
        fontFamily = YantraMono,
        fontSize = YantraType.meta,
        fontWeight = FontWeight.W700,
        color = y.accentText,
    )
}

/** A session with its clock pinned, so it compares equal from one tick to the next. */
private fun FocusTimer.State.stilled(): FocusTimer.State = copy(remainingSecs = 0, elapsedSecs = 0)
