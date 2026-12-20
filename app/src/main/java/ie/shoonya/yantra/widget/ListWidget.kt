package ie.shoonya.yantra.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.wrapContentHeight
import androidx.glance.layout.wrapContentWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ie.shoonya.yantra.App
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.MainActivity
import ie.shoonya.yantra.R
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.time.todayMidnight
import ie.shoonya.yantra.data.db.PropertyValueEntity
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterJson
import ie.shoonya.yantra.data.filter.completedVariant
import ie.shoonya.yantra.ui.components.dateLabel
import ie.shoonya.yantra.ui.components.dateTimeLabel
import ie.shoonya.yantra.ui.components.deadlineLabel
import ie.shoonya.yantra.ui.components.selectConfig
import ie.shoonya.yantra.widget.actions.ToggleDoneAction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import ie.shoonya.yantra.ui.theme.YantraColors
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.data.label.LabelPalette

/**
 * Glance-state keys for the configured binding and per-widget settings — see [YantraListWidget]
 * docs. Settings live in Glance state rather than [WidgetPrefs] because a live render session only
 * reacts to state changes, so writing here is what makes a settings screen take effect at once.
 */
object ListWidgetKeys {
    val NODE_ID = stringPreferencesKey("nodeId")
    val IS_SMART = booleanPreferencesKey("isSmart")
    /** Scrim alpha as a percentage, 50..100. */
    val OPACITY = intPreferencesKey("opacity")
    val SHOW_DONE = booleanPreferencesKey("showDone")
}

/** Defaults for the settings in [ListWidgetKeys], shared with the settings screen. */
object ListWidgetDefaults {
    const val OPACITY = 94
    const val SHOW_DONE = true
    const val MIN_OPACITY = 50
}

/** Built-in def ids the widget renders, resolved once per data flow. */
private data class WidgetDefIds(val due: String?, val deadline: String?, val priority: String?) {
    val all: List<String> get() = listOfNotNull(due, deadline, priority, BuiltIns.ASSIGNEE_DEF_ID)
}

/** Glance-free row model — no Compose-UI types (ImageVector/painter) allowed here. */
data class WidgetRow(
    val id: String,
    val title: String,
    val done: Boolean,
    /** The task glyph's middle state, so a widget shows the same three states the app does. */
    val inProgress: Boolean,
    val dueLabel: String?,
    val dueOverdue: Boolean,
    val hasReminder: Boolean,
    val deadlineLabel: String?,
    val deadlineOverdue: Boolean,   // ≤ today: drives the red label
    val deadlinePast: Boolean,      // strictly before today: drives OVERDUE grouping
    val priorityColor: Long?,
    val listName: String?,          // source list, shown on aggregating (smart) widgets
    /**
     * The task's labels, as `#name` and the hue each is drawn in.
     *
     * Stored colours, not display ones: the widget resolves them against its own light/dark at
     * render time, the same way the app does, because a widget can be looking at a theme the app
     * is not.
     */
    val labels: List<WidgetLabel> = emptyList(),
    /**
     * The repository this row came from, as a colour.
     *
     * Null when only one workspace is open — a colour that always means the same thing means
     * nothing — which is the same rule the smart list screen applies to the hue it prints on a
     * list name. Here it is a rule down the leading edge instead, because a widget row has no
     * spare text to carry it and the edge is width nothing else wants.
     */
    val workspaceHue: Long? = null,
    /**
     * The colour of the list this row came from, as a stored palette value.
     *
     * The list gets a *word* and the repository gets the *edge*, which is the whole of how a widget
     * row carries two facts on two lines of text. Hue alone could not: five swatches seed both, so
     * the same green can be a list here and a repository there, and a reader with one stripe and
     * one tinted word can still tell which is which by where it sits.
     */
    val listColor: Long? = null,
    /** The due date is today — the accent chip, as on a list page. */
    val dueToday: Boolean = false,
    /** The assignee's login, undecorated; the chip says "You" when it is the reader. */
    val assignee: String? = null,
    /** The repository this row lives in, so "is this me?" is asked of the right login. */
    val workspaceId: String = "",
    /** The due date and time and the deadline as values, for the shared row-meta rule (RowMeta.kt). */
    val dueDate: java.time.LocalDate? = null,
    val dueTime: java.time.LocalTime? = null,
    val deadlineDate: java.time.LocalDate? = null,
)

/** One label on a widget row: what it says and the ink it says it in. */
data class WidgetLabel(
    val name: String,
    val color: Long?,
    /** The label's own id, so the view's rule can pin it — see [buildRows]. Last, and defaulted. */
    val id: String = "",
)

sealed interface WidgetItem {
    /** [urgent] marks the overdue section. Drawn neutral: the rows carry the crimson (design-system C3). */
    data class Header(val label: String, val urgent: Boolean = false) : WidgetItem
    data class Task(val row: WidgetRow) : WidgetItem
}

data class WidgetData(
    val title: String,
    val summary: String,
    val items: List<WidgetItem>,
    val nodeId: String?,
    val isSmart: Boolean,
    val state: ListWidgetState = ListWidgetState.READY,
    /** How many are done (today, on the Today widget). Said as a quiet count, never as rows. */
    val doneCount: Int = 0,
    /** How many are still open — the "N to go" at the heading's far edge. */
    val openCount: Int = 0,
)

/**
 * Why a list widget is showing what it is. Every state that is not READY is designed — a sentence
 * and one way out — because a blank panel on a home screen reads as "broken" whatever the reason.
 */
enum class ListWidgetState {
    /** The first frame, before the data flow has answered. */
    LOADING,
    /** A list widget that was placed but never given a list (the picker was backed out of). */
    UNBOUND,
    /** Its list or view was deleted, here or on another device. */
    GONE,
    /** The Today widget with no Today view: a first run, before any workspace exists. */
    NO_WORKSPACE,
    /** Reading the data threw. The widget says so and offers the app rather than drawing nothing. */
    ERROR,
    READY,
}

/** What an empty widget says, and the one key under it. */
data class EmptyCopy(val line: String, val action: EmptyAction?)

enum class EmptyAction(val label: String) {
    ADD("Add a task"),
    CHOOSE("Choose a list"),
    OPEN("Open Yantra"),
}

/**
 * Pure: the empty widget's words for a state. Only READY with no rows is good news; every other
 * empty widget is a question the user can answer in one tap.
 */
internal fun emptyCopyFor(state: ListWidgetState, isToday: Boolean): EmptyCopy = when (state) {
    ListWidgetState.LOADING -> EmptyCopy("", null)
    ListWidgetState.UNBOUND -> EmptyCopy("Pick what this widget shows", EmptyAction.CHOOSE)
    ListWidgetState.GONE ->
        if (isToday) EmptyCopy("Today isn't here yet", EmptyAction.OPEN)
        else EmptyCopy("This list was removed", EmptyAction.CHOOSE)
    ListWidgetState.NO_WORKSPACE -> EmptyCopy("Set Yantra up to see your day", EmptyAction.OPEN)
    ListWidgetState.ERROR -> EmptyCopy("Couldn't read your tasks", EmptyAction.OPEN)
    ListWidgetState.READY ->
        if (isToday) EmptyCopy("Nothing left today", EmptyAction.ADD)
        else EmptyCopy("All clear", EmptyAction.ADD)
}

private const val DAY_MS = 86_400_000L

/**
 * How many completed tasks the Today widget will show under DONE. Deliberately small: the widget
 * exists to answer "what is left", and a day's finished work is a footnote to that, not the body.
 */
private const val DONE_LIMIT = 3

/**
 * Type and rhythm for one widget size. A home-screen widget is read at arm's length, in passing,
 * usually one-handed — it needs to be *bigger* than the same list inside the app, not smaller.
 * The previous ramp (13sp rows in a 3x3 cell) was app-sized content dropped into a widget box.
 */
private data class WidgetMetrics(
    val header: TextUnit,
    val summary: TextUnit,
    val rowTitle: TextUnit,
    val meta: TextUnit,
    val section: TextUnit,
    val box: Dp,
    val rowGap: Dp,
    val pad: Dp,
    val addButton: Dp,
    /**
     * The one size both header glyphs draw at. They were each the key minus a different number,
     * which put a 10dp overflow beside a 12dp plus; these are the calendar widget's key and glyph,
     * so the two panes in the family have the same header controls.
     */
    val glyph: Dp,
) {
    companion object {
        /** Anything under this is a strip, not a panel, and has to stay terse. */
        private val COMPACT = 150.dp

        fun forSize(size: DpSize): WidgetMetrics =
            if (size.height < COMPACT) WidgetMetrics(
                // The widget sub-ramp (WidgetType): the app's tokens, nothing invented.
                header = WidgetType.titleCompact, summary = WidgetType.caption,
                rowTitle = WidgetType.rowCompact, meta = WidgetType.caption, section = WidgetType.section,
                box = 20.dp, rowGap = 4.dp, pad = WidgetSpace.edgeCompact,
                addButton = WidgetSpace.keyCompact, glyph = 16.dp,
            ) else WidgetMetrics(
                header = WidgetType.title, summary = WidgetType.meta,
                rowTitle = WidgetType.row, meta = WidgetType.meta, section = WidgetType.section,
                box = 22.dp, rowGap = 7.dp, pad = WidgetSpace.edge,
                addButton = WidgetSpace.key, glyph = 18.dp,
            )
    }
}

/**
 * Pure mapper — unit-testable, no Android deps beyond java.time.
 *
 * [hideTodayDue] drops a bare "Today" due label. Inside a widget titled *Today* every row is
 * due today, so the subtitle was a line of text per row that carried no information — the only
 * dates left are the ones that say something (an overdue date, or a time of day).
 */
internal fun buildRows(
    nodes: List<NodeEntity>,
    values: List<PropertyValueEntity>,
    due: String?,
    deadline: String?,
    priority: String?,
    priorityColors: Map<String, Long>,
    parentTitles: Map<String, String> = emptyMap(),
    hideTodayDue: Boolean = false,
    labels: Map<String, List<WidgetLabel>> = emptyMap(),
    workspaceHues: Map<String, Long> = emptyMap(),
    /** Source list id → the colour that list wears, on the widgets that name a source list. */
    parentColors: Map<String, Long> = emptyMap(),
    /** What the view has already said — see [ie.shoonya.yantra.data.filter.Salience]. */
    grammar: ie.shoonya.yantra.data.filter.RowGrammar =
        ie.shoonya.yantra.data.filter.Salience.grammar(
            ie.shoonya.yantra.data.filter.ViewContext(null, singleWorkspace = false)
        ),
): List<WidgetRow> {
    val byNode = values.groupBy { it.nodeId }
    val todayStart = todayMidnight()
    return nodes.map { n ->
        val dueRow = byNode[n.id]?.firstOrNull { it.defId == due }
        val deadlineRow = byNode[n.id]?.firstOrNull { it.defId == deadline }
        val prio = byNode[n.id]?.firstOrNull { it.defId == priority }?.vText
        WidgetRow(
            id = n.id,
            title = Links.plain(n.title.orEmpty()).ifBlank { "Untitled" },
            done = n.done,
            inProgress = n.inProgress,
            dueLabel = dueRow?.vDate
                ?.let { if (dueRow.vBool == true) dateTimeLabel(it) else dateLabel(it) }
                ?.takeUnless { hideTodayDue && it == dateLabel(todayStart) },
            dueOverdue = dueRow?.vDate?.let { it < todayStart } == true,
            hasReminder = dueRow?.vNumber != null,
            deadlineLabel = deadlineRow?.vDate?.let { deadlineLabel(it) },
            deadlineOverdue = deadlineRow?.vDate?.let { it < todayStart + DAY_MS } == true,
            deadlinePast = deadlineRow?.vDate?.let { it < todayStart } == true,
            // Keyed by the lower-cased option name: `!high` in a file is the High option.
            priorityColor = prio?.let { priorityColors[it.lowercase()] },
            listName = n.parentId?.let { parentTitles[it] },
            // A tag the rule pins is on every row here, so printing it is printing it twice.
            labels = labels[n.id].orEmpty()
                .filterNot { ie.shoonya.yantra.data.label.LabelCanon.namesTag(grammar.pinned, it.id) },
            workspaceHue = workspaceHues[n.workspaceId],
            listColor = n.parentId?.let { parentColors[it] },
            dueToday = dueRow?.vDate?.let { it >= todayStart && it < todayStart + DAY_MS } == true,
            assignee = byNode[n.id]?.firstOrNull { it.defId == BuiltIns.ASSIGNEE_DEF_ID }
                ?.vText?.takeIf { it.isNotBlank() },
            workspaceId = n.workspaceId,
            dueDate = dueRow?.vDate?.let { ie.shoonya.yantra.data.time.localDateOf(it) },
            dueTime = dueRow?.takeIf { it.vBool == true }?.vDate?.let {
                java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            },
            deadlineDate = deadlineRow?.vDate?.let { ie.shoonya.yantra.data.time.localDateOf(it) },
        )
    }
}

/**
 * Today widget: OVERDUE / TODAY sections; headers omitted when only one section has rows —
 * a lone "TODAY" over a Today widget is a label for something already named by the title.
 * The overdue header carries its count, since "how much is late" is the one number worth
 * reading before you read any row. A deadline-only task belongs to OVERDUE only when the
 * deadline is strictly past — "Due today" under an OVERDUE header would read self-contradictory.
 */
internal fun groupToday(rows: List<WidgetRow>, done: List<WidgetRow> = emptyList()): List<WidgetItem> {
    val (overdue, today) = rows.partition { it.dueOverdue || (it.deadlinePast && it.dueLabel == null) }
    val open: List<WidgetItem> = if (overdue.isEmpty() || today.isEmpty()) {
        rows.map { WidgetItem.Task(it) }
    } else buildList {
        add(WidgetItem.Header("OVERDUE · ${overdue.size}", urgent = true))
        overdue.forEach { add(WidgetItem.Task(it)) }
        add(WidgetItem.Header("TODAY"))
        today.forEach { add(WidgetItem.Task(it)) }
    }
    if (done.isEmpty()) return open
    return open + WidgetItem.Header("DONE · ${done.size}") + done.map { WidgetItem.Task(it) }
}

/**
 * The one list widget: shows a chosen list or smart list. [ListWidgetProvider] serves the
 * configurable variant; [TodayWidgetReceiver] serves [TodayWidget], which always resolves the
 * Today smart list.
 *
 * Binding lives in Glance state ([ListWidgetKeys]) because a live render session only reacts
 * to state changes and composition-observed flows — it never re-runs provideGlance. The
 * config activity writes state, so the just-placed widget re-composes immediately; the
 * [WidgetPrefs] fallback keeps widgets placed before the Glance migration working.
 */
open class YantraListWidget : GlanceAppWidget() {

    // Not Single: with Single every layout decision is made against the *minimum* 180x110dp
    // from the provider info, so a widget the user dragged out to 4x4 was still being typeset
    // for a matchbox. Responsive rather than Exact because there are exactly two layouts worth
    // having ([WidgetMetrics]) — Exact would recompose (and re-collect the data flow) for every
    // size the launcher reports, to land on one of the same two answers.
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(180.dp, 110.dp), DpSize(300.dp, 240.dp))
    )

    protected open val forceToday: Boolean = false

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val prefsBinding: Pair<String, Boolean>? = if (forceToday) null else {
            WidgetPrefs.nodeId(context, widgetId)
                ?.let { it to WidgetPrefs.isSmart(context, widgetId) }
        }
        provideContent {
            val state = currentState<Preferences>()
            val binding = if (forceToday) null else {
                state[ListWidgetKeys.NODE_ID]?.let { it to (state[ListWidgetKeys.IS_SMART] ?: false) }
                    ?: prefsBinding
            }
            val showDone = state[ListWidgetKeys.SHOW_DONE] ?: ListWidgetDefaults.SHOW_DONE
            val opacity = state[ListWidgetKeys.OPACITY] ?: ListWidgetDefaults.OPACITY
            val dataFlow = remember(binding, showDone) {
                dataFlow(container, binding, showDone).catch { e ->
                    // A widget that throws while composing is replaced by the launcher's "Can't
                    // load widget" and stays that way until it is re-placed. Caught here, it says
                    // so in its own words and offers the app, and the next refresh retries.
                    android.util.Log.w("YantraWidget", "list widget data failed", e)
                    emit(
                        WidgetData(
                            if (forceToday) "Today" else "Yantra", "", emptyList(), null, false,
                            ListWidgetState.ERROR,
                        )
                    )
                }
            }
            val data by dataFlow.collectAsState(
                WidgetData(if (forceToday) "Today" else "", "", emptyList(), null, false, ListWidgetState.LOADING)
            )
            YantraWidgetTheme(context) {
                ListContent(data, opacity = opacity, widgetId = widgetId, isToday = forceToday)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun dataFlow(
        container: AppContainer,
        binding: Pair<String, Boolean>?,
        showDone: Boolean,
    ): Flow<WidgetData> = flow {
        val (nodeId, isSmart) = when {
            forceToday -> container.nodes.todaySmartList()?.id to true
            else -> binding?.first to (binding?.second ?: false)
        }
        if (nodeId == null) {
            emit(
                WidgetData(
                    if (forceToday) "Today" else "Yantra", "", emptyList(), null, false,
                    if (forceToday) ListWidgetState.NO_WORKSPACE else ListWidgetState.UNBOUND,
                )
            )
            return@flow
        }
        // A bound list that no longer exists. Without this the widget kept the old id and drew an
        // empty "List" forever — indistinguishable from a list with nothing in it.
        if (!isSmart && container.nodes.byId(nodeId) == null) {
            emit(WidgetData(if (forceToday) "Today" else "Yantra", "", emptyList(), nodeId, false, ListWidgetState.GONE))
            return@flow
        }

        val defs = container.properties.builtInDefsOnce()
        val dueDef = defs.firstOrNull { it.name.equals(BuiltIns.DUE_NAME, ignoreCase = true) }
        val deadlineDef = defs.firstOrNull { it.name.equals(BuiltIns.DEADLINE_NAME, ignoreCase = true) }
        val priorityDef = defs.firstOrNull { it.name.equals(BuiltIns.PRIORITY_NAME, ignoreCase = true) }
        val defIds = WidgetDefIds(dueDef?.id, deadlineDef?.id, priorityDef?.id)
        val priorityColors: Map<String, Long> = priorityDef
            ?.let { def -> selectConfig(def).options.mapNotNull { o -> o.color?.let { o.name.lowercase() to it } }.toMap() }
            ?: emptyMap()

        // The repository as a colour, resolved once: workspaces do not open and close while a
        // widget is on screen, and the widget re-renders from scratch when they do.
        //
        // Asked of the container, which is the only thing that knows the local workspace exists and
        // the only thing that reads the colour somebody actually chose. Counted from the registry
        // before, so a device with Personal and one linked repo counted *one* workspace and drew no
        // spine at all — on the surface that has nothing but the spine to say which repo a row came
        // from.
        val workspaceHues: Map<String, Long> = container.workspaceColours()
            .mapNotNull { (id, name) -> LabelPalette.byName(name)?.let { id to it.light } }
            .toMap()

        // Two flows folded into one so the combine below stays inside its five-argument overload.
        val labelFlow = combine(
            container.db.labelDao().all(),
            container.db.labelDao().allNodeLabels(),
        ) { defs, links ->
            val byId = ie.shoonya.yantra.data.label.LabelCanon.byId(defs)
            links.mapNotNull { link -> byId[link.labelId]?.let { link.nodeId to WidgetLabel(it.name, it.color, it.id) } }
                .groupBy({ it.first }, { it.second })
        }

        val titleFlow = container.nodes.observe(nodeId)
        val smartDef = if (isSmart) container.smartLists.defById(nodeId) else null
        if (isSmart && smartDef == null) {
            emit(WidgetData(if (forceToday) "Today" else "Yantra", "", emptyList(), nodeId, true, ListWidgetState.GONE))
            return@flow
        }
        // What you finished today is the other half of "today", and it is the half that makes a
        // list widget feel like it is reporting rather than nagging. The same rules, asked the
        // opposite question — see [completedVariant].
        // The view's own rule, decoded once for everything that needs it. It used to be read only
        // inside the done-section branch, which meant the widget could not ask what its own view
        // had already said.
        val viewFilter = smartDef?.let {
            runCatching { FilterJson.decodeFromString(Filter.serializer(), it.filterJson) }.getOrNull()
        }
        // What a row here may say. The widget is the second surface that had hand-rolled this;
        // now both ask the same function — ROW_SALIENCE.md.
        val grammar = ie.shoonya.yantra.data.filter.Salience.grammar(
            ie.shoonya.yantra.data.filter.ViewContext(
                filter = viewFilter,
                singleWorkspace = workspaceHues.isEmpty(),
            )
        )
        val doneFlow: Flow<List<NodeEntity>> = if (forceToday && showDone && smartDef != null) {
            val filter = viewFilter
            filter?.let { completedVariant(it) }
                ?.let { flipped ->
                    val json = FilterJson.encodeToString(Filter.serializer(), flipped)
                    container.smartLists.query(smartDef.copy(filterJson = json))
                }
                ?: flowOf(emptyList())
        } else flowOf(emptyList())
        // Open work only on this flow. On a plain list widget that is the whole story and the
        // header keeps the done tally; the Today widget re-admits what was finished today via
        // [doneFlow], below the open rows.
        val itemsFlow: Flow<Triple<List<NodeEntity>, String, Int>> =
            if (isSmart) container.smartLists.query(smartDef!!).map { tasks ->
                Triple(tasks, if (tasks.size == 1) "1 task" else "${tasks.size} tasks", 0)
            }
            else container.nodes.children(nodeId).map { children ->
                val tasks = children.filter { it.type == NodeType.TASK }
                Triple(tasks.filterNot { it.done }, "${tasks.count { it.done }} of ${tasks.size} done", tasks.count { it.done })
            }

        emitAll(
            itemsFlow.flatMapLatest { (tasks, summary, doneHere) ->
                combine(
                    titleFlow,
                    container.db.propertyDao().valuesForNodes(tasks.map { it.id }, defIds.all),
                    container.nodes.allLists(),
                    doneFlow,
                    labelFlow,
                ) { node, values, lists, allDone, labels ->
                    // "Done" has to mean *done today*, or the section fills with anything ever
                    // completed that still matches the date rule and quietly grows forever.
                    // There is no completed_at column, so updatedAt is the proxy: a task
                    // completed today was, necessarily, touched today.
                    val midnight = todayMidnight()
                    val doneTasks = allDone
                        .filter { it.updatedAt >= midnight }
                        .sortedByDescending { it.updatedAt }
                    // Source-list names only where rows aggregate across lists (smart views).
                    val parentTitles = if (isSmart) {
                        lists.associate { it.id to (it.title?.ifBlank { "Untitled" } ?: "Untitled") }
                    } else emptyMap()
                    // A name, resolved to a value here so the row model stays Glance-free and the
                    // widget can swap it for its dark twin against whatever theme it is drawn in.
                    val parentColors = if (!isSmart) emptyMap() else lists.mapNotNull { l ->
                        LabelPalette.byName(l.color)?.let { l.id to it.light }
                    }.toMap()
                    val rows = buildRows(
                        tasks, values, defIds.due, defIds.deadline, defIds.priority,
                        priorityColors, parentTitles,
                        // Filter-driven rather than keyed off which widget class you are: a
                        // hand-made list of today's tasks hid nothing, and the Today widget was
                        // hiding it for the wrong reason.
                        hideTodayDue = forceToday ||
                            defIds.due?.let {
                                ie.shoonya.yantra.data.filter.Field.Prop(it) in grammar.pinned
                            } == true,
                        labels = labels,
                        // One gate, at the call site, so the row's own `workspaceHue != null`
                        // check and the engine's opinion cannot disagree.
                        workspaceHues = if (grammar.spine == null) emptyMap() else workspaceHues,
                        parentColors = parentColors,
                        grammar = grammar,
                    )
                    // Capped: the completed section is a record of the day, not an archive, and
                    // it must never push the open work off the widget.
                    val doneRows = buildRows(
                        doneTasks.take(DONE_LIMIT), emptyList(), defIds.due, defIds.deadline,
                        defIds.priority, priorityColors, parentTitles, hideTodayDue = true,
                        labels = labels,
                        workspaceHues = if (grammar.spine == null) emptyMap() else workspaceHues,
                        parentColors = parentColors,
                        grammar = grammar,
                    )
                    WidgetData(
                        title = Links.plain(node?.title.orEmpty()).ifBlank { if (forceToday) "Today" else "List" },
                        summary = if (forceToday && doneTasks.isNotEmpty()) {
                            "${rows.size} of ${rows.size + doneTasks.size}"
                        } else summary,
                        items = if (forceToday) groupToday(rows, doneRows)
                                else rows.map { WidgetItem.Task(it) },
                        nodeId = nodeId,
                        isSmart = isSmart,
                        doneCount = if (forceToday) doneTasks.size else doneHere,
                        openCount = rows.size,
                    )
                }
            }
        )
    }
}

class TodayWidget : YantraListWidget() {
    override val forceToday: Boolean = true
}

private fun open(context: Context, target: WidgetIntents.Target) =
    actionStartActivity(WidgetIntents.intent(context, target))

/** "Sun 20 Dec" — the date at the heading's far edge, as the Week page sets it. */
private fun todayDate(): String =
    java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))

/** Row geometry, in dp: the list page's task row, at widget scale. */
private object RowGeo {
    const val GLYPH = 24f
    /** Glyph plus its gap: the title's left edge, as on a list page (37 there, at a 26 glyph). */
    const val LEAD = 35f
    const val PAD_V = 6f
    /** One line of title at the row size, in the app's face with its line spacing. */
    const val TITLE_LINE = 21f
    /** Title to meta line, and the meta line itself (12.5sp in the app's face). */
    const val META_GAP = 3f
    const val META_LINE = 17f
    const val FOOTER = 36f
}

/**
 * Pure: how many rows fit in [available] dp, given each row's height, leaving room for the footer
 * line whenever anything is left out. Never a row cut by the widget's edge — what does not fit is
 * counted ("+N more") instead.
 */
internal fun rowsThatFit(heights: List<Float>, available: Float, footer: Float): Int {
    val n = heights.size
    for (k in n downTo 0) {
        val need = heights.take(k).sum() + if (k < n) footer else 0f
        if (need <= available) return k
    }
    return 0
}

/** The footer's words: what was left out, then what is done. Empty when there is nothing to say. */
internal fun footerText(hidden: Int, done: Int): String = listOfNotNull(
    if (hidden > 0) "$hidden more" else null,
    if (done > 0) "$done done" else null,
).joinToString(" · ")

/**
 * The list widget: a piece of the list page.
 *
 * The Week page's heading — the large W800 word (Today wears the highlighter wash) with the date or
 * the count at the far edge — then the list page's task rows: the bhupura glyph, the title in the
 * app's face up to two lines, one line of PropertyChips under it. Done tasks are not rows; they are
 * a quiet count in the footer, beside the "+" that adds one. Rows are fitted to the widget and what
 * does not fit is counted, never cut.
 */
@Composable
private fun ListContent(data: WidgetData, opacity: Int, widgetId: Int, isToday: Boolean) {
    val context = LocalContext.current
    val palette = LocalWidgetPalette.current
    val size = LocalSize.current
    val m = WidgetMetrics.forSize(size)
    val compact = size.height < 150.dp
    val container = (context.applicationContext as App).container
    val status = yantraStatusColors(context)
    WidgetPanel(opacity = opacity, pad = m.pad, padV = m.pad) {
        // ---- heading ----
        val headTap = data.nodeId?.let { open(context, WidgetIntents.Target.Node(it, data.isSmart)) }
            ?: open(context, WidgetIntents.Target.App)
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(headTap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WashHeading(
                data.title.ifEmpty { if (isToday) "Today" else " " },
                if (compact) WidgetType.title else WidgetType.hero,
                wash = isToday,
            )
            val edge = when {
                isToday -> todayDate()
                data.state == ListWidgetState.READY && data.openCount > 0 -> "${data.openCount} to go"
                data.state == ListWidgetState.READY && data.doneCount > 0 -> "All done"
                else -> ""
            }
            WText(
                edge, WidgetType.meta, WWeight.Medium, end = true,
                modifier = GlanceModifier.defaultWeight().padding(start = WidgetSpace.s),
                pick = { it.textDim },
            )
        }

        val rows = data.items.filterIsInstance<WidgetItem.Task>().map { it.row }.filterNot { it.done }
        if (rows.isEmpty()) {
            val copy = emptyCopyFor(data.state, isToday)
            val action = when (copy.action) {
                EmptyAction.ADD -> data.nodeId?.let {
                    open(context, WidgetIntents.Target.QuickAdd(it, data.isSmart, widgetId))
                }
                EmptyAction.CHOOSE -> open(context, WidgetIntents.Target.Configure(widgetId))
                EmptyAction.OPEN -> open(context, WidgetIntents.Target.App)
                null -> null
            }
            EmptyState(
                copy, action, m, good = data.state == ListWidgetState.READY,
                done = if (data.state == ListWidgetState.READY) data.doneCount else 0,
            )
            return@WidgetPanel
        }

        // ---- rows, fitted ----
        val textW = size.width.value - m.pad.value * 2 - RowGeo.LEAD
        val prepared = rows.map { row ->
            val me = container.credentials.login(row.workspaceId)
            val parts = widgetMetaParts(
                row, me,
                listedUnder = if (isToday) java.time.LocalDate.now() else null,
                showList = data.isSmart,
            )
            val meta = TextPainter.meta(context, parts, row.workspaceId, m.meta.value, status, textW)
            val lines = if (compact) 1 else TextPainter.lineCount(context, row.title, m.rowTitle.value, WWeight.Medium, textW, 2)
            val h = RowGeo.PAD_V * 2 +
                maxOf(RowGeo.GLYPH, RowGeo.TITLE_LINE * lines + (if (meta != null) RowGeo.META_GAP + RowGeo.META_LINE else 0f))
            Triple(row, meta, lines) to h
        }
        val headH = (if (compact) WidgetType.title.value else WidgetType.hero.value) * 1.3f + WidgetSpace.s.value
        val available = size.height.value - m.pad.value * 2 - headH
        // The footer (the add key, the counts) is always drawn, so the rows get what is left of it.
        val fit = rowsThatFit(prepared.map { it.second }, available - RowGeo.FOOTER, 0f)
        Spacer(GlanceModifier.height(WidgetSpace.s))
        Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
            prepared.take(fit).forEach { (p, _) ->
                val (row, meta, lines) = p
                TaskRow(row, meta, lines, palette, m, textW)
            }
        }

        // ---- footer: add, and what is not shown ----
        Row(
            modifier = GlanceModifier.fillMaxWidth().height(RowGeo.FOOTER.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (data.nodeId != null) {
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .cornerRadius(KEY_RADIUS)
                        .clickable(open(context, WidgetIntents.Target.QuickAdd(data.nodeId, data.isSmart, widgetId))),
                    contentAlignment = Alignment.Center,
                ) {
                    // The Week page's add line: a quiet plus in the dim ink, under the rows.
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_add),
                        contentDescription = "Add task",
                        colorFilter = ColorFilter.tint(palette.dim),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }
            }
            WText(
                footerText(prepared.size - fit, data.doneCount), WidgetType.meta, WWeight.Medium, end = true,
                modifier = GlanceModifier.defaultWeight().clickable(headTap),
                pick = { it.textDim },
            )
        }
    }
}

/**
 * The empty widget: the app's mark, one line, and the way out. The bindu at rest when the news is
 * good (with what was done today under it), the empty frame when the widget needs something.
 */
@Composable
private fun EmptyState(
    copy: EmptyCopy,
    onAction: androidx.glance.action.Action?,
    metrics: WidgetMetrics,
    good: Boolean,
    done: Int,
) {
    val palette = LocalWidgetPalette.current
    if (copy.line.isEmpty()) return
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                provider = ImageProvider(if (good) R.drawable.ic_widget_mark else R.drawable.ic_widget_check_idle),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (good) palette.accent else palette.frame),
                modifier = GlanceModifier.size(28.dp),
            )
            Spacer(GlanceModifier.size(WidgetSpace.s))
            WText(
                if (good && done > 0) "${copy.line} · $done done" else copy.line,
                WidgetType.rowCompact, WWeight.Medium, maxLines = 2,
                modifier = GlanceModifier.wrapContentWidth(),
                pick = { it.textMuted },
            )
            if (onAction != null && copy.action != null) {
                Spacer(GlanceModifier.size(WidgetSpace.m))
                // A worded key: a capsule on the accent's wash — the app's Soft button.
                Box(
                    modifier = GlanceModifier
                        .background(palette.keyFill)
                        .cornerRadius(KEY_RADIUS)
                        .clickable(onAction)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    WText(
                        copy.action.label, WidgetType.rowCompact, WWeight.Bold,
                        modifier = GlanceModifier.wrapContentWidth(),
                        pick = { it.accent },
                    )
                }
            }
        }
    }
}

/**
 * A task row, as the list page draws it: the glyph (tick in place), the title in the app's face up
 * to two lines, and one line of chips under it on the title's left edge. No spine and no coloured
 * meta words — the chips carry the facts, each in its own colour.
 */
@Composable
private fun TaskRow(
    row: WidgetRow,
    meta: android.graphics.Bitmap?,
    lines: Int,
    palette: WidgetPalette,
    m: WidgetMetrics,
    textW: Float,
) {
    val context = LocalContext.current
    val toggle = actionRunCallback<ToggleDoneAction>(
        actionParametersOf(
            ToggleDoneAction.NodeId to row.id,
            ToggleDoneAction.Done to row.done,
        )
    )
    val priorityTint = row.priorityColor?.let { ColorProvider(Color(it)) }
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = RowGeo.PAD_V.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // The glyph's whole column is the toggle, so a press meant to tick never opens the task.
        Box(
            modifier = GlanceModifier.clickable(toggle).padding(end = (RowGeo.LEAD - RowGeo.GLYPH).dp),
            contentAlignment = Alignment.TopStart,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_check_idle),
                contentDescription = "Mark done",
                colorFilter = ColorFilter.tint(
                    if (row.inProgress) palette.frame else priorityTint ?: palette.frame
                ),
                modifier = GlanceModifier.size(RowGeo.GLYPH.dp),
            )
            if (row.inProgress) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_check_progress_ring),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(palette.accent),
                    modifier = GlanceModifier.size(RowGeo.GLYPH.dp),
                )
            }
        }
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .padding(top = 2.dp)
                .clickable(open(context, WidgetIntents.Target.Node(row.id, false))),
        ) {
            WText(row.title, m.rowTitle, WWeight.Medium, maxLines = lines, maxWidth = textW.dp)
            if (meta != null) {
                Spacer(GlanceModifier.height(RowGeo.META_GAP.dp))
                val d = context.resources.displayMetrics.density
                Image(
                    provider = ImageProvider(meta),
                    contentDescription = null,
                    modifier = GlanceModifier.width((meta.width / d).dp).height((meta.height / d).dp),
                )
            }
        }
    }
}

