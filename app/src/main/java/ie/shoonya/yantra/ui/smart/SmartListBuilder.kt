package ie.shoonya.yantra.ui.smart

import ie.shoonya.yantra.ui.components.IconKey
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import ie.shoonya.yantra.ui.components.revealIn
import ie.shoonya.yantra.ui.components.revealOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.LabelEntity
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.PropertyDefEntity
import ie.shoonya.yantra.data.db.SmartListDefEntity
import ie.shoonya.yantra.data.filter.DateOp
import ie.shoonya.yantra.data.filter.DayRef
import ie.shoonya.yantra.data.filter.DayRel
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterJson
import ie.shoonya.yantra.data.filter.Line
import ie.shoonya.yantra.data.filter.Match
import ie.shoonya.yantra.data.filter.Pick
import ie.shoonya.yantra.data.filter.Place
import ie.shoonya.yantra.data.filter.PriorityOp
import ie.shoonya.yantra.data.filter.inPlaces
import ie.shoonya.yantra.data.filter.RuleForm
import ie.shoonya.yantra.data.filter.RuleNames
import ie.shoonya.yantra.data.filter.Show
import ie.shoonya.yantra.data.filter.SortBy
import ie.shoonya.yantra.data.filter.SortSpec
import ie.shoonya.yantra.data.filter.Span
import ie.shoonya.yantra.data.filter.SubtaskOp
import ie.shoonya.yantra.data.filter.TimeOp
import ie.shoonya.yantra.data.filter.Who
import ie.shoonya.yantra.data.filter.dayWords
import ie.shoonya.yantra.data.filter.hasUnknown
import ie.shoonya.yantra.data.filter.minutesWords
import ie.shoonya.yantra.data.filter.parseFilter
import ie.shoonya.yantra.data.filter.words
import ie.shoonya.yantra.data.filter.ChipKind
import ie.shoonya.yantra.data.filter.RuleWord
import ie.shoonya.yantra.data.filter.WhenPreset
import ie.shoonya.yantra.data.filter.WordKind
import ie.shoonya.yantra.data.filter.blank
import ie.shoonya.yantra.data.filter.chipWords
import ie.shoonya.yantra.data.filter.kind
import ie.shoonya.yantra.data.filter.ruleWords
import ie.shoonya.yantra.data.filter.saysSomething
import ie.shoonya.yantra.data.filter.toSets
import ie.shoonya.yantra.data.filter.withSets
import ie.shoonya.yantra.data.filter.QueryContext
import ie.shoonya.yantra.data.filter.QueryResult
import ie.shoonya.yantra.data.filter.readRule
import ie.shoonya.yantra.data.filter.ruleText
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.sync.Credentials
import ie.shoonya.yantra.data.workspace.WorkspaceEntry
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.ButtonTone
import ie.shoonya.yantra.ui.components.SheetActions
import ie.shoonya.yantra.ui.components.YantraSheet
import ie.shoonya.yantra.ui.components.chipStyleFor
import ie.shoonya.yantra.ui.components.ChipSize
import ie.shoonya.yantra.ui.components.NeutralChip
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.components.YantraField
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.rememberTitleScroll
import ie.shoonya.yantra.ui.components.LargeTitle
import ie.shoonya.yantra.ui.components.selectConfig
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraRadius
import ie.shoonya.yantra.ui.theme.YantraText
import ie.shoonya.yantra.ui.theme.YantraType
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The page a smart list's rule is written on.
 *
 * It edits a [RuleForm], not a [Filter]: a handful of fixed choices and a column of plain lines,
 * each of which reads as what it means — "Due · before · Friday". Tapping a line opens it in
 * place; nothing here is a dialog, which is what cured the label picker that could not scroll (it
 * was a fixed column inside an alert, and the page it now sits on scrolls like any other).
 *
 * Everything the form cannot draw is kept as a line of its own and written back untouched; that,
 * and every translation between lines and the stored rule, is [RuleForm]'s and is tested there.
 * This file only draws.
 *
 * Laid out by the page law (DESIGN.md §2.3): one ground, no outlines and no rules, a control told
 * from the page by its fill, and one large word — the header's.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmartListBuilderSheet(
    defs: List<PropertyDefEntity>,
    labels: List<LabelEntity>,
    lists: List<NodeEntity>,
    /**
     * Every workspace on this device. Empty or single means the control is not drawn at all — reach
     * is not a question worth asking someone who has one repo.
     */
    workspaces: List<WorkspaceEntry>,
    onCreateLabel: suspend (String) -> LabelEntity,
    onDismiss: () -> Unit,
    onCreate: (String, Filter, List<SortSpec>, String?) -> Unit,
    initialName: String = "",
    /**
     * The rule to open on, for editing an existing smart list. Null creates a new one. Everything
     * else about the sheet is identical — the same controls decide the same things, so editing is
     * not a second screen that can drift from the one that made the list.
     */
    editing: SmartListDefEntity? = null,
) {
    val y = Yantra.colors
    val container = appContainer()
    // The workspace's own scale, most pressing first: it is what "at least Medium" counts down.
    val priorities = remember(defs) {
        defs.firstOrNull { it.id == BuiltIns.PRIORITY_DEF_ID }
            ?.let { selectConfig(it).options.map { o -> o.name } }
            ?.ifEmpty { null } ?: RuleForm.DEFAULT_PRIORITIES
    }
    // Read through this device's workspaces first: the rule names them by another phone's ids.
    val stored = remember(editing?.nodeId) {
        editing?.let { parseFilter(it.filterJson).inPlaces(workspaces.map { w -> Place(w.id, w.slug) }) }
    }
    var name by remember { mutableStateOf(initialName) }
    var form by remember(editing?.nodeId) { mutableStateOf(stored?.let { RuleForm.from(it, priorities) } ?: RuleForm()) }
    /** The rule as sets of chips — see [toSets]. Show and workspaces stay on [form]. */
    var sets by remember(editing?.nodeId) { mutableStateOf(form.toSets()) }
    var homeId by remember { mutableStateOf(editing?.homeParentId ?: lists.firstOrNull()?.id) }
    var pickingHome by remember { mutableStateOf(false) }

    val names = remember(labels, lists) {
        object : RuleNames {
            // A saved rule may name another workspace's row for a tag shown once here, so a
            // remembered id is matched by the tag it spells.
            override fun label(id: String) = labels.firstOrNull { LabelCanon.sameTag(it.id, id) }?.name
            override fun list(id: String) = lists.firstOrNull { it.id == id }?.let { it.title?.ifBlank { null } ?: "Untitled" }
        }
    }
    val me = remember {
        container.credentials.login(Credentials.ACCOUNT)
            ?: workspaces.firstNotNullOfOrNull { container.credentials.login(it.id) }
    }
    fun filter() = form.withSets(sets).toFilter(
        RuleForm.Saving(me = me, slugs = workspaces.mapNotNull { w -> w.slug?.let { w.id to it } }.toMap())
    )
    fun save() {
        // Order is Settings' now (Order tasks by); a saved list keeps the tie-break it had.
        val order = editing?.sortJson?.let {
                runCatching { FilterJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(SortSpec.serializer()), it) }.getOrNull()
            }
            ?: form.withSets(sets).defaultSort()
        onCreate(name.trim(), filter(), order, homeId)
    }

    val scroll = rememberScrollState()
    val titleScroll = rememberTitleScroll(scroll)
    val heading = if (editing != null) "Edit smart list" else "New smart list"
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = y.page,
        // A page, not a card over one: no handle and no rounded shoulders to say otherwise.
        dragHandle = null,
        shape = RectangleShape,
    ) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(
                title = heading,
                onBack = onDismiss,
                collapsed = titleScroll.past,
                largeTitle = false,
            ) {
                // Within reach however far down the page has been scrolled.
                YantraButton("Save", onClick = ::save, tone = ButtonTone.Quiet, enabled = name.isNotBlank())
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scroll)
                    .padding(horizontal = PAGE_MARGIN)
                    .padding(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(26.dp),
            ) {
                // The column's own 26dp spacing is the gap under it (the band's 20dp + 6dp before).
                LargeTitle(heading, titleScroll, bottom = 0.dp)
                YantraField(value = name, onValue = { name = it }, placeholder = "Name — e.g. This week", modifier = Modifier.fillMaxWidth())

                // What the rule finds right now, so a rule that finds nothing is seen before it is saved.
                val json = remember(form, sets) { FilterJson.encodeToString(Filter.serializer(), filter()) }
                val found by remember(json) {
                    runCatching {
                        container.smartLists.query(SmartListDefEntity("", scopeRootId = editing?.scopeRootId, filterJson = json, sortJson = null, homeParentId = null, applyOnCreateJson = null))
                            .map<List<NodeEntity>, List<NodeEntity>?> { it }
                    }.getOrDefault(flowOf(null))
                }.collectAsState(initial = null)

                RuleChips(
                    form = form,
                    sets = sets,
                    names = names,
                    priorities = priorities,
                    labels = labels,
                    lists = lists,
                    workspaces = workspaces,
                    count = found?.size,
                    onCreateLabel = onCreateLabel,
                    onForm = { form = it },
                    onSets = { sets = it },
                )
                if (stored?.hasUnknown() == true && sets.flatten().any { (it as? Line.Raw)?.filter is Filter.Unknown }) {
                    Quiet("One condition was written by a newer Yantra. It is kept exactly as it is, and until this phone is updated it filters nothing here.")
                }

                found?.let { tasks -> Matches(tasks) }

                if (lists.isNotEmpty()) {
                    Group("New tasks land in") {
                        Tile(Modifier.clickable(role = Role.Button) { pickingHome = !pickingHome }) {
                            Words(listOf(names.list(homeId.orEmpty()) ?: "Choose a list"))
                            androidx.compose.animation.AnimatedVisibility(visible = pickingHome, enter = revealIn, exit = revealOut) {
                                Column {
                                    Spacer(Modifier.height(12.dp))
                                    Chips {
                                        lists.forEach { l ->
                                            SelectChip(names.list(l.id).orEmpty(), homeId == l.id, size = ChipSize.Small) { homeId = l.id; pickingHome = false }
                                        }
                                    }
                                }
                            }
                        }
                        Quiet("A task added from this view is filed there.")
                    }
                }

                YantraButton(
                    if (editing != null) "Save changes" else "Create smart list",
                    onClick = ::save,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = name.isNotBlank(),
                )
            }
        }
    }
}

// ---- the page's few shapes ----

@Composable
private fun Group(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(label)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Quiet(text: String) {
    Text(text, fontFamily = YantraText, fontSize = YantraType.meta, lineHeight = YantraType.meta * 1.45f, color = Yantra.colors.textMuted)
}

/** A control's ground: the one fill that tells it from the page. No outline. */
@Composable
private fun Tile(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(YantraRadius.panel))
            .background(Yantra.colors.tileWarm)
            .then(modifier)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        content = content,
    )
}

/**
 * A line's words: what it is about in full ink, the rest quieter, a middle dot between.
 *
 * One string, so a long line wraps as a sentence does instead of breaking into columns.
 */
@Composable
private fun Words(words: List<String>, modifier: Modifier = Modifier) {
    val y = Yantra.colors
    Text(
        buildAnnotatedString {
            words.forEachIndexed { i, w ->
                if (i > 0) withStyle(SpanStyle(color = y.textDim)) { append("  ·  ") }
                withStyle(
                    SpanStyle(
                        color = if (i == 0) y.textPrimary else y.textSecondary,
                        fontWeight = if (i == 0) FontWeight.W700 else FontWeight.W500,
                    )
                ) { append(w) }
            }
        },
        modifier = modifier,
        fontFamily = YantraText,
        fontSize = YantraType.row,
        lineHeight = YantraType.row * 1.4f,
    )
}

// ---- editors: what a line opens into ----

@Composable
private fun LineEditor(
    line: Line,
    priorities: List<String>,
    labels: List<LabelEntity>,
    lists: List<NodeEntity>,
    onCreateLabel: suspend (String) -> LabelEntity,
    onChange: (Line) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (line) {
            is Line.Date -> DateEditor(line, onChange)
            is Line.Priority -> {
                Chips { PriorityOp.entries.forEach { o -> Small(o.label, line.op == o) { onChange(priorityFor(o, line, priorities)) } } }
                when (line.op) {
                    PriorityOp.IS, PriorityOp.IS_NOT -> Chips {
                        priorities.forEach { p ->
                            val on = line.levels.any { LabelCanon.key(it) == LabelCanon.key(p) }
                            Small(p, on) { onChange(line.copy(levels = if (on) line.levels.filterNot { LabelCanon.key(it) == LabelCanon.key(p) } else line.levels + p)) }
                        }
                    }
                    // The top of the scale down to the one chosen.
                    PriorityOp.AT_LEAST -> Chips {
                        priorities.forEachIndexed { i, p -> Small(p, line.levels.size == i + 1) { onChange(line.copy(levels = priorities.take(i + 1))) } }
                    }
                    else -> Unit
                }
            }
            is Line.Assignee -> {
                Chips {
                    Small("me", line.who == Who.ME && !line.not) { onChange(Line.Assignee(Who.ME)) }
                    Small("not me", line.who == Who.ME && line.not) { onChange(Line.Assignee(Who.ME, not = true)) }
                    Small("someone else", line.who == Who.SOMEONE_ELSE) { onChange(Line.Assignee(Who.SOMEONE_ELSE)) }
                    Small("nobody", line.who == Who.NOBODY) { onChange(Line.Assignee(Who.NOBODY)) }
                    Small("anybody", line.who == Who.ANYBODY) { onChange(Line.Assignee(Who.ANYBODY)) }
                    Small("a person", line.who == Who.PERSON && !line.not) { onChange(Line.Assignee(Who.PERSON, line.name)) }
                    Small("not a person", line.who == Who.PERSON && line.not) { onChange(Line.Assignee(Who.PERSON, line.name, not = true)) }
                }
                if (line.who == Who.PERSON) {
                    YantraField(line.name, { onChange(line.copy(name = it)) }, placeholder = "GitHub login", modifier = Modifier.fillMaxWidth())
                }
            }
            is Line.Labels -> LabelsSheet(line, labels, onCreateLabel, onChange)
            is Line.Lists -> {
                Chips {
                    Small("any of", line.pick != Pick.NONE) { onChange(line.copy(pick = Pick.ANY)) }
                    Small("none of", line.pick == Pick.NONE) { onChange(line.copy(pick = Pick.NONE)) }
                }
                FindAndPick(
                    items = lists,
                    name = { it.title?.ifBlank { null } ?: "Untitled" },
                    key = { it.lowercase() },
                    isOn = { it.id in line.ids },
                    recency = { it.updatedAt },
                    noun = "list",
                    onToggle = { l -> onChange(line.copy(ids = if (l.id in line.ids) line.ids - l.id else line.ids + l.id)) },
                )
            }
            is Line.Title -> {
                Chips {
                    Small("contains", !line.not) { onChange(line.copy(not = false)) }
                    Small("doesn't contain", line.not) { onChange(line.copy(not = true)) }
                }
                YantraField(line.text, { onChange(line.copy(text = it)) }, placeholder = "Words in the title", modifier = Modifier.fillMaxWidth())
            }
            is Line.Subtasks -> Chips { SubtaskOp.entries.forEach { o -> Small(o.label, line.op == o) { onChange(Line.Subtasks(o)) } } }
            is Line.Time -> {
                Chips { TimeOp.entries.forEach { o -> Small(o.label, line.op == o) { onChange(line.copy(op = o)) } } }
                if (line.op == TimeOp.AT_LEAST || line.op == TimeOp.LESS_THAN) {
                    Chips { listOf(15, 30, 60, 120, 240, 480).forEach { m -> Small(minutesWords(m), line.minutes == m) { onChange(line.copy(minutes = m)) } } }
                    NumberField(line.minutes, "Minutes") { onChange(line.copy(minutes = it.coerceAtLeast(0))) }
                }
            }
            is Line.Started -> Chips {
                Small("is started", line.value) { onChange(Line.Started(true)) }
                Small("is not started", !line.value) { onChange(Line.Started(false)) }
            }
            is Line.Group, is Line.Raw -> Unit
        }
    }
}

@Composable
private fun Small(label: String, selected: Boolean, onClick: () -> Unit) =
    SelectChip(label, selected, size = ChipSize.Small, onClick = onClick)

/** Changing how priority is compared keeps what it was compared against, where that still means something. */
private fun priorityFor(op: PriorityOp, line: Line.Priority, priorities: List<String>): Line.Priority = when (op) {
    PriorityOp.AT_LEAST -> {
        // From the lowest level already chosen, upward; the top level when nothing was.
        val lowest = priorities.indexOfLast { p -> line.levels.any { LabelCanon.key(it) == LabelCanon.key(p) } }
        Line.Priority(op, priorities.take(if (lowest >= 0) lowest + 1 else 1))
    }
    PriorityOp.IS, PriorityOp.IS_NOT ->
        Line.Priority(op, if (line.op == PriorityOp.AT_LEAST) line.levels.takeLast(1) else line.levels.ifEmpty { priorities.take(1) })
    else -> Line.Priority(op)
}

@Composable
private fun NumberField(value: Int, placeholder: String, onValue: (Int) -> Unit) {
    // Its own text, so the field can be emptied on the way to typing a different number.
    var text by remember { mutableStateOf(value.toString()) }
    if (text.toIntOrNull() != value && text.isNotEmpty()) text = value.toString()
    YantraField(
        text,
        { t -> text = t.filter(Char::isDigit).take(5); text.toIntOrNull()?.let(onValue) },
        placeholder = placeholder,
        modifier = Modifier.width(132.dp),
        keyboard = KeyboardType.Number,
    )
}

@Composable
private fun DateEditor(line: Line.Date, onChange: (Line) -> Unit) {
    Chips {
        Small(BuiltIns.DUE_NAME, line.defId == BuiltIns.DUE_DEF_ID) { onChange(line.copy(defId = BuiltIns.DUE_DEF_ID)) }
        Small(BuiltIns.DEADLINE_NAME, line.defId == BuiltIns.DEADLINE_DEF_ID) { onChange(line.copy(defId = BuiltIns.DEADLINE_DEF_ID)) }
    }
    Chips { DateOp.entries.forEach { o -> Small(o.label, line.op == o) { onChange(line.copy(op = o)) } } }
    when {
        line.op == DateOp.IN -> Chips { Span.entries.forEach { s -> Small(s.label, line.span == s) { onChange(line.copy(span = s)) } } }
        line.op == DateOp.BETWEEN -> {
            SectionLabel("From")
            DayPicker(line.day) { onChange(line.copy(day = it)) }
            SectionLabel("To")
            DayPicker(line.until) { onChange(line.copy(until = it)) }
            Quiet("Both days are included.")
        }
        line.op.days == 1 -> DayPicker(line.day) { onChange(line.copy(day = it)) }
    }
}

/**
 * Choosing a day: one that moves (tomorrow, Friday, the end of next week, in 10 days) or one that
 * does not (a date off the calendar).
 *
 * Its own small calendar rather than [ie.shoonya.yantra.ui.components.DueSheet]: that sheet is a
 * due date's — it carries a time and a reminder and is titled "Due" — and a condition wants a bare
 * day.
 */
@Composable
private fun DayPicker(day: DayRef, onPick: (DayRef) -> Unit) {
    val counted = day.rel == DayRel.DAY && (day.n > 1 || day.n < -1)
    var calendar by remember { mutableStateOf(false) }
    Chips {
        listOf(DayRef.TODAY, DayRef.days(1), DayRef.days(-1)).forEach { d -> Small(dayWords(d), day == d) { calendar = false; onPick(d) } }
        DayOfWeek.entries.forEach { w ->
            val d = DayRef.weekday(w)
            Small(w.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), day == d) { calendar = false; onPick(d) }
        }
        listOf(
            DayRef(DayRel.WEEK_START), DayRef(DayRel.WEEK_END), DayRef(DayRel.WEEK_START, 1), DayRef(DayRel.WEEK_END, 1),
            DayRef(DayRel.MONTH_START), DayRef(DayRel.MONTH_END),
        ).forEach { d -> Small(dayWords(d).removePrefix("the "), day == d) { calendar = false; onPick(d) } }
        Small("in … days", counted && day.n > 0) { calendar = false; onPick(DayRef.days(if (counted) kotlin.math.abs(day.n) else 7)) }
        Small("… days ago", counted && day.n < 0) { calendar = false; onPick(DayRef.days(if (counted) -kotlin.math.abs(day.n) else -7)) }
        Small(if (day.date != null) dayWords(day) else "a date", day.date != null || calendar) { calendar = !calendar }
    }
    if (counted && !calendar) {
        NumberField(kotlin.math.abs(day.n), "Days") { n -> onPick(DayRef.days(if (day.n < 0) -n.coerceAtLeast(2) else n.coerceAtLeast(2))) }
    }
    androidx.compose.animation.AnimatedVisibility(visible = calendar, enter = revealIn, exit = revealOut) {
        // The app's one date picker (design-system C5): the same month as every sheet's.
        ie.shoonya.yantra.ui.components.YantraDatePicker(
            selected = day.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            onSelect = { onPick(DayRef.on(it)); calendar = false },
        )
    }
}

/**
 * Pick some of many: what is chosen, a field to find the rest, and a short shelf of the likeliest.
 *
 * Built for the day there are two hundred labels, not the day there are fifteen. Every option as a
 * chip is fine at fifteen and a wall at sixty, so the shelf never holds more than [SHELF] at rest:
 *
 *   chosen      always shown, first, so what the rule says is never off-screen
 *   at rest     the most recently touched of the rest, up to the shelf, and "All N" to see every one
 *   typing      only the matches, best first (starts-with before contains), capped the same way;
 *               past the cap it says how many more match, so the answer is "keep typing"
 *
 * [onMake] adds "Make …" when what was typed matches nothing exactly; null where making one is not
 * a thing (lists are made on Home, not from inside a rule).
 */
@Composable
private fun <T> FindAndPick(
    items: List<T>,
    name: (T) -> String,
    key: (String) -> String,
    isOn: (T) -> Boolean,
    recency: (T) -> Long,
    noun: String,
    onToggle: (T) -> Unit,
    onMake: ((String) -> Unit)? = null,
    /** The chip's words, where they differ from the searchable name ("Not #someday"). */
    shown: (T) -> String = name,
) {
    val y = Yantra.colors
    var find by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    val q = key(find.trim())
    val chosen = items.filter(isOn)
    val rest = items.filterNot(isOn)
    val candidates = if (q.isEmpty()) {
        rest.sortedByDescending(recency)
    } else {
        rest.filter { key(name(it)).contains(q) }
            .sortedWith(compareBy<T>({ !key(name(it)).startsWith(q) }, { name(it).lowercase() }))
    }
    val room = (SHELF - chosen.size).coerceAtLeast(3)
    val shelf = if (all && q.isEmpty()) candidates.sortedBy { name(it).lowercase() } else candidates.take(room)
    val hidden = candidates.size - shelf.size

    if (items.size > SHELF || onMake != null) {
        YantraField(
            find, { find = it },
            placeholder = when {
                items.isEmpty() -> "Name a new $noun"
                onMake != null -> "Find or make a $noun"
                else -> "Find a $noun"
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Chips {
        chosen.forEach { Small(shown(it), true) { onToggle(it) } }
        shelf.forEach { Small(shown(it), false) { onToggle(it) } }
        if (onMake != null && q.isNotEmpty() && items.none { key(name(it)) == q }) {
            NeutralChip(
                "Make “${find.trim()}”",
                onClick = { onMake(find.trim()); find = "" },
                mark = YantraMark.Add,
            )
        }
    }
    when {
        q.isNotEmpty() && hidden > 0 ->
            Text("$hidden more match — keep typing", fontSize = YantraType.meta, color = y.textDim)
        q.isNotEmpty() && candidates.isEmpty() && chosen.none { key(name(it)).contains(q) } && onMake == null ->
            Text("No $noun called that", fontSize = YantraType.meta, color = y.textDim)
        q.isEmpty() && (hidden > 0 || all) -> Text(
            if (all) "Show fewer" else "All ${rest.size} ${noun}s",
            fontSize = YantraType.meta,
            fontWeight = FontWeight.W600,
            // The secondary ink and a row's height: a word you press, not an accent link
            // (design-system C15, C22).
            color = y.textSecondary,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable { all = !all }
                .wrapContentHeight(Alignment.CenterVertically),
        )
    }
}

/** At most this many options at rest, chosen ones included: two or three rows of chips on a phone. */
private const val SHELF = 8


// ---- the chip builder ----

/** What a sheet is open on: one chip of one set, or one of the rule-wide questions. */
private data class Target(val set: Int, val index: Int? = null, val kind: ChipKind? = null, val special: Special? = null)

private enum class Special { STATUS, WORKSPACE, ADD, MORE }

/** Kinds whose first state is already a condition ("assigned to me"), so opening one adds it. */
private val ADDED_ON_OPEN = setOf(ChipKind.ASSIGNED, ChipKind.STARTED, ChipKind.SUBTASKS, ChipKind.TIME)

/**
 * The rule as chips, for everyone: no simple mode and pro mode, one builder that grows.
 *
 *   one set       every question on the page as a chip — set ones in the accent, the rest quiet —
 *                 so a first-timer sees what can be asked without opening anything
 *   "none of"     inside each chip's sheet, so leaving things out is a tap, not a minus sign
 *   more sets     "Or another set" — each set a rule tile of what it asks; a task shows if it fits any
 *
 * Every edit is live: the count under the chips moves as a chip changes, sheet open or not. A chip
 * that ends up saying nothing (no labels left chosen) is dropped when its sheet closes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleChips(
    form: RuleForm,
    sets: List<List<Line>>,
    names: RuleNames,
    priorities: List<String>,
    labels: List<LabelEntity>,
    lists: List<NodeEntity>,
    workspaces: List<WorkspaceEntry>,
    count: Int?,
    onCreateLabel: suspend (String) -> LabelEntity,
    onForm: (RuleForm) -> Unit,
    onSets: (List<List<Line>>) -> Unit,
) {
    val y = Yantra.colors
    var target by remember { mutableStateOf<Target?>(null) }
    /** "Type instead": the rule as words in a field, read back into chips as it is typed. */
    var typing by remember { mutableStateOf<String?>(null) }
    var typedWrong by remember { mutableStateOf<String?>(null) }
    val strangers = form.workspaces.filter { id -> workspaces.none { it.id == id } }
    val asksWhere = workspaces.size > 1 || strangers.isNotEmpty()

    fun pruned(all: List<List<Line>>): List<List<Line>> {
        val said = all.map { set -> set.filter { it.saysSomething() } }
        return if (said.size > 1) said.filter { it.isNotEmpty() }.ifEmpty { listOf(emptyList()) } else said
    }
    fun close() { target = null; onSets(pruned(sets)) }

    /** Writes [line] where [t] points — a new chip when it has no index yet — and points there. */
    fun put(t: Target, line: Line): Target {
        val set = sets.getOrNull(t.set) ?: return t
        val at = t.index?.takeIf { it in set.indices }
        val next = if (at == null) set + line else set.toMutableList().also { it[at] = line }
        onSets(sets.toMutableList().also { it[t.set] = next })
        return t.copy(index = at ?: set.size)
    }
    fun open(set: Int, kind: ChipKind) {
        val t = Target(set, kind = kind)
        target = if (kind in ADDED_ON_OPEN) put(t, kind.blank()) else t
    }

    // ---- the rule-wide chips: status and, with more than one repo, where to look ----
    @Composable
    fun ruleWide() {
        SelectChip(if (form.show == Show.ALL) "Any status" else form.show.label, form.show != Show.ALL) {
            target = Target(0, special = Special.STATUS)
        }
        if (asksWhere) {
            val named = form.workspaces.map { id -> workspaces.firstOrNull { it.id == id }?.name ?: form.slugs[id] ?: "Unknown workspace" }
            SelectChip(if (named.isEmpty()) "Everywhere" else named.joinToString(", "), named.isNotEmpty()) {
                target = Target(0, special = Special.WORKSPACE)
            }
        }
    }

    val typed = typing
    if (typed != null) {
        TypedRule(
            text = typed,
            wrong = typedWrong,
            onText = { text ->
                typing = text
                val context = QueryContext(
                    label = { tag ->
                        labels.firstOrNull { LabelCanon.key(it.name.filterNot(Char::isWhitespace)) == LabelCanon.key(tag) }?.id
                    },
                    list = { name ->
                        lists.firstOrNull { (it.title ?: "").filterNot(Char::isWhitespace).equals(name, ignoreCase = true) }?.id
                    },
                    priority = { p -> priorities.firstOrNull { LabelCanon.key(it) == LabelCanon.key(p) } },
                    raws = sets.flatten().filterIsInstance<Line.Raw>().associateBy { "{" + it.words(names).joinToString(" ") + "}" },
                )
                when (val read = readRule(text, context)) {
                    is QueryResult.Read -> { typedWrong = null; onForm(form.copy(show = read.show)); onSets(read.sets) }
                    is QueryResult.Wrong -> typedWrong = read.why
                }
            },
            onDone = { typing = null; typedWrong = null; onSets(pruned(sets)) },
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (sets.size <= 1) {
            val set = sets.firstOrNull().orEmpty()
            SectionLabel("Show tasks that are")
            Chips {
                ruleWide()
                set.forEachIndexed { i, line ->
                    SelectChip(line.chipWords(names), true) { target = Target(0, i, line.kind()) }
                }
                ChipKind.COMMON.filter { k -> set.none { it.kind() == k } }.forEach { k ->
                    SelectChip(k.label, false) { open(0, k) }
                }
                NeutralChip("More", onClick = { target = Target(0, special = Special.MORE) }, mark = YantraMark.Add)
            }
        } else {
            SectionLabel("Show")
            Chips { ruleWide() }
            sets.forEachIndexed { s, set ->
                Tile {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(if (s == 0) "Tasks that are" else "Or tasks that are", Modifier.weight(1f))
                        IconKey(
                            YantraMark.Close, "Remove this set",
                            onClick = { target = null; onSets(pruned(sets.filterIndexed { j, _ -> j != s })) },
                            markSize = YantraIcons.Small, onClickLabel = "Remove this set",
                        )
                    }
                    Chips {
                        set.forEachIndexed { i, line ->
                            SelectChip(line.chipWords(names), true) { target = Target(s, i, line.kind()) }
                        }
                        NeutralChip("Add", onClick = { target = Target(s, special = Special.ADD) }, mark = YantraMark.Add, compact = true)
                    }
                }
            }
        }

        // "Or another set": a word you press, with its mark (design-system C6, C22).
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(YantraRadius.pill))
                    .clickable(role = Role.Button, onClickLabel = "Add another set of conditions") {
                        val grown = pruned(sets).let { if (it.size == 1 && it[0].isEmpty()) it else it + listOf(emptyList()) }
                        onSets(grown)
                        target = Target(grown.size - 1, special = Special.ADD)
                    }
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YantraIcon(YantraMark.Add, size = YantraIcons.Small, tint = y.textSecondary, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Or another set", fontFamily = YantraText, fontSize = YantraType.label, fontWeight = FontWeight.W600, color = y.textSecondary)
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (sets.size > 1) "A task shows if it fits any set" else "For “this, or else that”",
                fontFamily = YantraText, fontSize = YantraType.meta, color = y.textDim,
            )
        }

        RuleWordsLine(ruleWords(form.show, sets, names), labels)
        ie.shoonya.yantra.ui.components.WordKey(
            "Type instead",
            onClick = { target = null; typedWrong = null; typing = ruleText(ruleWords(form.show, sets, names)) },
            modifier = Modifier.padding(top = 0.dp),
        )
    }

    // ---- the sheet ----
    val t = target ?: return
    val set = sets.getOrNull(t.set)
    val line = t.index?.let { set?.getOrNull(it) }
    val title = when (t.special) {
        Special.STATUS -> "Status"
        Special.WORKSPACE -> "Look in"
        Special.ADD -> "Add to this set"
        Special.MORE -> "More"
        null -> t.kind?.label?.removeSuffix("…") ?: "Condition"
    }
    YantraSheet(
        onDismiss = ::close,
        title = title,
        scrollable = true,
        footer = {
            SheetActions(
                confirmLabel = count?.let { "Show $it" } ?: "Done",
                onConfirm = ::close,
                dismissLabel = if (line != null) "Remove" else null,
                onDismiss = if (line != null) ({
                    val idx = t.index!!
                    onSets(pruned(sets.toMutableList().also { it[t.set] = set!!.filterIndexed { j, _ -> j != idx } }))
                    target = null
                }) else null,
            )
        },
    ) {
        when {
            t.special == Special.STATUS -> {
                Chips { Show.entries.forEach { s -> SelectChip(s.label, form.show == s) { onForm(form.copy(show = s)) } } }
                Quiet("Open hides finished tasks. Started is what you have swiped to start.")
            }
            t.special == Special.WORKSPACE -> Chips {
                SelectChip("Everywhere", form.workspaces.isEmpty()) { onForm(form.copy(workspaces = emptySet())) }
                workspaces.forEach { w ->
                    SelectChip(w.name, w.id in form.workspaces) {
                        onForm(form.copy(workspaces = if (w.id in form.workspaces) form.workspaces - w.id else form.workspaces + w.id))
                    }
                }
                strangers.forEach { id ->
                    SelectChip(form.slugs[id] ?: "Unknown workspace", true) { onForm(form.copy(workspaces = form.workspaces - id)) }
                }
            }
            t.special == Special.ADD || t.special == Special.MORE -> {
                val present = set.orEmpty().mapNotNull { it.kind() }.toSet()
                val offer = if (t.special == Special.MORE) ChipKind.MORE else ChipKind.COMMON.filter { it !in present } + ChipKind.MORE
                Chips { offer.forEach { k -> NeutralChip(k.label, onClick = { open(t.set, k) }, mark = YantraMark.Add) } }
                Quiet(if (t.special == Special.ADD) "Every chip in a set must match. Sets are joined by or." else "Rarely needed. Each becomes a chip of its own.")
            }
            line is Line.Group || line is Line.Raw -> {
                Words(listOf(line.chipWords(names)))
                Quiet("Made elsewhere, so it has no chips of its own. It is kept exactly as it is; remove it to change it.")
            }
            t.kind == ChipKind.WHEN -> WhenSheet(line as? Line.Date) { target = put(t, it) }
            t.kind == ChipKind.PRIORITY -> PrioritySheet(line as? Line.Priority, priorities) { target = put(t, it) }
            t.kind == ChipKind.LABELS -> LabelsSheet(line as? Line.Labels ?: Line.Labels(Pick.ANY), labels, onCreateLabel) { target = put(t, it) }
            t.kind == ChipKind.LIST -> ListsSheet(line as? Line.Lists ?: Line.Lists(Pick.ANY), lists) { target = put(t, it) }
            t.kind != null -> LineEditor(line ?: t.kind.blank(), priorities, labels, lists, onCreateLabel) { target = put(t, it) }
        }
    }
}

/** Two or three named ways of one thing, as a segmented row of [SelectChip]s. */
@Composable
private fun <T> Ways(ways: List<Pair<T, String>>, chosen: T?, onPick: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ways.forEach { (v, label) -> SelectChip(label, chosen == v, Modifier.weight(1f), stretch = true) { onPick(v) } }
    }
}

@Composable
private fun WhenSheet(line: Line.Date?, onChange: (Line) -> Unit) {
    var field by remember { mutableStateOf(line?.defId ?: BuiltIns.DUE_DEF_ID) }
    val preset = line?.let { WhenPreset.of(it) }
    var custom by remember { mutableStateOf(line != null && preset == null) }
    Ways(listOf(BuiltIns.DUE_DEF_ID to BuiltIns.DUE_NAME, BuiltIns.DEADLINE_DEF_ID to BuiltIns.DEADLINE_NAME), line?.defId ?: field) { d ->
        field = d
        line?.let { onChange(it.copy(defId = d)) }
    }
    Chips {
        WhenPreset.entries.forEach { p -> SelectChip(p.label, !custom && preset == p) { custom = false; onChange(p.line(field)) } }
        SelectChip("Custom…", custom) {
            custom = !custom
            if (custom && line == null) onChange(Line.Date(field, DateOp.ON_OR_BEFORE, DayRef.TODAY))
        }
    }
    if (custom) {
        // The whole editor, once asked for: before, after, between, any day.
        DateEditor(line ?: Line.Date(field, DateOp.ON_OR_BEFORE, DayRef.TODAY), onChange)
    } else {
        Quiet("Custom… is for before, after or between particular days.")
    }
}

@Composable
private fun PrioritySheet(line: Line.Priority?, priorities: List<String>, onChange: (Line) -> Unit) {
    val excluding = line?.op == PriorityOp.IS_NOT
    val levels = if (line?.op == PriorityOp.NONE || line?.op == PriorityOp.ANY) emptyList() else line?.levels.orEmpty()
    fun has(p: String) = levels.any { LabelCanon.key(it) == LabelCanon.key(p) }
    Ways(listOf(false to "Any of", true to "None of"), excluding) { ex ->
        onChange(Line.Priority(if (ex) PriorityOp.IS_NOT else PriorityOp.IS, levels))
    }
    Chips {
        priorities.forEach { p ->
            SelectChip(if (excluding && has(p)) "Not $p" else p, has(p)) {
                val next = if (has(p)) levels.filterNot { LabelCanon.key(it) == LabelCanon.key(p) } else levels + p
                onChange(Line.Priority(if (excluding) PriorityOp.IS_NOT else PriorityOp.IS, next))
            }
        }
        SelectChip("No priority", line?.op == PriorityOp.NONE) { onChange(Line.Priority(PriorityOp.NONE)) }
    }
    Quiet(if (excluding) "Tasks with none of these priorities, including tasks with none at all." else "Pick more than one to show any of them.")
}

@Composable
private fun LabelsSheet(line: Line.Labels, labels: List<LabelEntity>, onCreateLabel: suspend (String) -> LabelEntity, onChange: (Line) -> Unit) {
    val scope = rememberCoroutineScope()
    val tags = remember(labels) { LabelCanon.distinct(labels) }
    fun has(l: LabelEntity) = line.ids.any { LabelCanon.sameTag(it, l.id) }
    Ways(listOf(Pick.ANY to "Any of", Pick.ALL to "All of", Pick.NONE to "None of"), line.pick) { onChange(line.copy(pick = it)) }
    FindAndPick(
        items = tags,
        name = { it.name },
        key = { LabelCanon.key(it) },
        isOn = ::has,
        recency = { it.updatedAt },
        noun = "label",
        onToggle = { l -> onChange(line.copy(ids = if (has(l)) line.ids.filterNot { LabelCanon.sameTag(it, l.id) } else line.ids + l.id)) },
        onMake = { wanted ->
            scope.launch {
                val made = runCatching { onCreateLabel(wanted) }.getOrNull() ?: return@launch
                onChange(line.copy(ids = line.ids + made.id))
            }
        },
        // Left out, it says so: "None of" chosen chips must not read like "Any of" ones.
        shown = { l -> (if (line.pick == Pick.NONE && has(l)) "Not #" else "#") + l.name },
    )
    Quiet(
        when (line.pick) {
            Pick.ANY -> "Tasks with at least one of these labels."
            Pick.ALL -> "Only tasks that carry every one of these labels."
            Pick.NONE -> "Tasks without any of these labels."
        }
    )
}

@Composable
private fun ListsSheet(line: Line.Lists, lists: List<NodeEntity>, onChange: (Line) -> Unit) {
    Ways(listOf(false to "In any of", true to "In none of"), line.pick == Pick.NONE) { none ->
        onChange(line.copy(pick = if (none) Pick.NONE else Pick.ANY))
    }
    FindAndPick(
        items = lists,
        name = { it.title?.ifBlank { null } ?: "Untitled" },
        key = { it.lowercase() },
        isOn = { it.id in line.ids },
        recency = { it.updatedAt },
        noun = "list",
        onToggle = { l -> onChange(line.copy(ids = if (l.id in line.ids) line.ids - l.id else line.ids + l.id)) },
        shown = { l -> (if (line.pick == Pick.NONE && l.id in line.ids) "Not " else "") + (l.title?.ifBlank { null } ?: "Untitled") },
    )
    Quiet(if (line.pick == Pick.NONE) "Everything outside these lists." else "A list includes its groups and subtasks.")
}

/** The rule in quick-add words, coloured as quick add colours them (`CaptureHighlight`). */
@Composable
private fun RuleWordsLine(words: List<RuleWord>, labels: List<LabelEntity>) {
    if (words.isEmpty()) return
    val y = Yantra.colors
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = y.textDim, fontWeight = FontWeight.W500)) { append("In words: ") }
        words.forEachIndexed { i, w ->
            val prev = words.getOrNull(i - 1)
            if (i > 0 && prev?.text != "(" && w.text != ")") append(" ")
            val ink = when (w.kind) {
                WordKind.STATUS, WordKind.JOIN -> y.textMuted
                WordKind.DATE -> y.due
                WordKind.PRIORITY -> y.overdue
                WordKind.LIST -> y.accentText
                WordKind.PERSON -> y.textSecondary
                WordKind.PLAIN -> y.textPrimary
                WordKind.LABEL -> chipStyleFor(
                    labels.firstOrNull { l -> w.labelId != null && LabelCanon.sameTag(l.id, w.labelId) }?.color?.let { androidx.compose.ui.graphics.Color(it) }
                ).text
            }
            withStyle(SpanStyle(color = ink, fontWeight = FontWeight.W700)) { append(w.text) }
        }
    }
    Text(text, fontFamily = YantraText, fontSize = YantraType.meta, lineHeight = YantraType.meta * 1.45f)
}

/** The count, and the first few tasks the rule finds, so a rule is judged by what it shows. */
@Composable
private fun Matches(tasks: List<NodeEntity>) {
    val y = Yantra.colors
    val container = appContainer()
    val shown = tasks.take(3).map { it.id }
    // Only the three drawn, and only priority: the frame is all a preview row needs from properties.
    val priority by remember(shown) {
        if (shown.isEmpty()) flowOf(emptyMap())
        else container.db.propertyDao().valuesForNodes(shown, listOf(BuiltIns.PRIORITY_DEF_ID))
            .map { vs -> vs.associate { it.nodeId to it.vText } }
    }.collectAsState(initial = emptyMap())
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${tasks.size}", style = ie.shoonya.yantra.ui.theme.YantraTextStyles.title, color = y.textPrimary)
            Spacer(Modifier.width(8.dp))
            Text(
                if (tasks.size == 1) "task matches now" else "tasks match now",
                fontFamily = YantraText, fontSize = YantraType.meta, color = y.textMuted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        tasks.take(3).forEach { n ->
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ie.shoonya.yantra.ui.components.TaskGlyph(
                    taskId = n.id, done = n.done, inProgress = n.inProgress,
                    onDone = {}, swipeProgress = { 0f }, priority = priority[n.id],
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    n.title?.ifBlank { null } ?: "Untitled",
                    fontFamily = YantraText, fontSize = YantraType.row, fontWeight = FontWeight.W500,
                    color = y.textPrimary, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        if (tasks.size > 3) {
            Text("and ${tasks.size - 3} more", fontFamily = YantraText, fontSize = YantraType.meta, color = y.textDim, modifier = Modifier.padding(start = 36.dp))
        }
    }
}


/**
 * The rule as words to edit. Each keystroke that reads as a rule changes the chips (and the count)
 * at once; one that doesn't says why, under the field, and changes nothing.
 */
@Composable
private fun TypedRule(text: String, wrong: String?, onText: (String) -> Unit, onDone: () -> Unit) {
    val y = Yantra.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Show tasks matching")
        // Many words, so a surface that holds lines (radius 16), not the one-line field capsule.
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = onText,
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = YantraText, fontSize = YantraType.row, fontWeight = FontWeight.W600,
                lineHeight = YantraType.row * 1.5f, color = y.textPrimary,
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(y.accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(YantraRadius.surface))
                .background(y.tileWarm)
                .padding(horizontal = 14.dp, vertical = 13.dp),
        )
        if (wrong != null) {
            // A warning sentence is in the secondary ink (design-system C3).
            Text(wrong, fontFamily = YantraText, fontSize = YantraType.meta, lineHeight = YantraType.meta * 1.45f, color = y.textSecondary)
        } else {
            Quiet("Space means all of these, a comma any of them, - leaves out, and OR joins sets. #label ~list @person !priority due:week")
        }
        ie.shoonya.yantra.ui.components.WordKey("Back to chips", onClick = onDone)
    }
}
