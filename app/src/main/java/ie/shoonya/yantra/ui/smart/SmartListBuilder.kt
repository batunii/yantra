package ie.shoonya.yantra.ui.smart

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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.sync.Credentials
import ie.shoonya.yantra.data.workspace.WorkspaceEntry
import ie.shoonya.yantra.ui.appContainer
import ie.shoonya.yantra.ui.components.ButtonTone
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
import ie.shoonya.yantra.ui.components.rememberHeaderFold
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
    /** The line that is open, by where it is. One at a time, so the page stays a list of lines. */
    var open by remember { mutableStateOf<List<Int>?>(null) }
    /** Null leaves the order alone: the saved one when editing, the rule's natural one when new. */
    var sort by remember { mutableStateOf<SortChoice?>(null) }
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
    fun filter() = form.toFilter(
        RuleForm.Saving(me = me, slugs = workspaces.mapNotNull { w -> w.slug?.let { w.id to it } }.toMap())
    )
    fun save() {
        val order = sort?.spec?.let(::listOf)
            ?: editing?.sortJson?.let {
                runCatching { FilterJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(SortSpec.serializer()), it) }.getOrNull()
            }
            ?: form.defaultSort()
        onCreate(name.trim(), filter(), order, homeId)
    }

    val fold = rememberHeaderFold()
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
                title = if (editing != null) "Edit smart list" else "New smart list",
                onBack = onDismiss,
                collapsed = fold.collapsed,
            ) {
                // Within reach however far down the page has been scrolled.
                YantraButton("Save", onClick = ::save, tone = ButtonTone.Quiet, enabled = name.isNotBlank())
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .nestedScroll(fold.connection)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PAGE_MARGIN)
                    .padding(top = 6.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(26.dp),
            ) {
                YantraField(value = name, onValue = { name = it }, placeholder = "Name — e.g. This week", modifier = Modifier.fillMaxWidth())

                // Only for a new list. On a saved one, "start from" is one tap that replaces a
                // rule somebody built, sitting above the rule it would replace.
                if (editing == null) {
                    Group("Start from") {
                        Chips {
                            Starter.entries.forEach { s ->
                                val made = s.form(priorities)
                                SelectChip(s.label, selected = form == made, size = ChipSize.Small) { form = made; open = null }
                            }
                        }
                    }
                }

                Group("Show") {
                    Chips { Show.entries.forEach { s -> SelectChip(s.label, form.show == s) { form = form.copy(show = s) } } }
                }

                // Workspaces the rule names that this phone has no way to recognise: shown, so they
                // can be taken off and the right one chosen, instead of riding along unseen.
                val strangers = form.workspaces.filter { id -> workspaces.none { it.id == id } }
                if (workspaces.size > 1 || strangers.isNotEmpty()) {
                    Group("Look in") {
                        Chips {
                            SelectChip("Everywhere", form.workspaces.isEmpty()) { form = form.copy(workspaces = emptySet()) }
                            workspaces.forEach { w ->
                                SelectChip(w.name, w.id in form.workspaces) {
                                    form = form.copy(workspaces = if (w.id in form.workspaces) form.workspaces - w.id else form.workspaces + w.id)
                                }
                            }
                            strangers.filter { it in form.slugs }.forEach { id ->
                                SelectChip(form.slugs.getValue(id), true) { form = form.copy(workspaces = form.workspaces - id) }
                            }
                            // Ids with no name are indistinguishable from each other, so they are one
                            // chip: two identical "From another device" chips asked which was which.
                            val nameless = strangers.filter { it !in form.slugs }
                            if (nameless.isNotEmpty()) {
                                SelectChip(
                                    if (nameless.size == 1) "Unknown workspace" else "${nameless.size} unknown workspaces",
                                    true,
                                ) { form = form.copy(workspaces = form.workspaces - nameless.toSet()) }
                            }
                        }
                        if (strangers.any { it !in form.slugs }) {
                            Quiet("This view was saved on another install and names workspaces this phone can't identify. Tap them off, then pick where to look.")
                        } else if (strangers.isNotEmpty()) {
                            Quiet("${strangers.mapNotNull { form.slugs[it] }.joinToString(", ")} isn't on this phone, so nothing from it shows here.")
                        }
                    }
                }

                Group("Conditions") {
                    // Asked only once there is something to combine.
                    if (form.lines.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Match.entries.forEach { m ->
                                SelectChip(m.label, form.match == m, Modifier.weight(1f), stretch = true) { form = form.copy(match = m) }
                            }
                        }
                    }
                    if (form.lines.isEmpty()) {
                        Quiet("No conditions yet, so this shows every ${if (form.show == Show.ALL) "" else form.show.label.lowercase() + " "}task. Add one below.")
                    }
                    form.lines.forEachIndexed { i, line ->
                        if (line is Line.Group) {
                            GroupTile(
                                group = line,
                                index = i,
                                match = form.match.other,
                                names = names,
                                priorities = priorities,
                                open = open,
                                onOpen = { open = if (open == it) null else it },
                                onRemove = { form = form.remove(it); open = null },
                                onAdd = { new -> val (next, at) = form.add(new, group = i); form = next; open = at },
                                editor = { path, l -> LineEditor(l, priorities, labels, lists, onCreateLabel) { form = form.replace(path, it) } },
                            )
                        } else {
                            LineTile(
                                line = line,
                                names = names,
                                isOpen = open == listOf(i),
                                onOpen = { open = if (open == listOf(i)) null else listOf(i) },
                                onRemove = { form = form.remove(listOf(i)); open = null },
                            ) { LineEditor(line, priorities, labels, lists, onCreateLabel) { form = form.replace(listOf(i), it) } }
                        }
                    }
                    if (stored?.hasUnknown() == true && form.lines.any { (it as? Line.Raw)?.filter is Filter.Unknown }) {
                        Quiet("One condition was written by a newer Yantra. It is kept exactly as it is, and until this phone is updated it filters nothing here.")
                    }
                }

                Group("Add a condition") {
                    Chips {
                        Adder.entries.forEach { a ->
                            NeutralChip(a.label, onClick = { val (next, at) = form.add(a.make(priorities)); form = next; open = at }, mark = YantraMark.Add)
                        }
                        // A group is the other combinator, so it is named for what it will be here.
                        NeutralChip(
                            if (form.match == Match.ALL) "Any of several" else "All of several",
                            onClick = {
                                val (next, at) = form.add(Line.Group(listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON, DayRef.TODAY))))
                                form = next; open = at + 0 // its first line, open and ready to be made into what was meant
                            },
                            mark = YantraMark.Add,
                        )
                    }
                }

                // What the rule finds right now, so a rule that finds nothing is seen before it is saved.
                val json = remember(form) { FilterJson.encodeToString(Filter.serializer(), filter()) }
                val count by remember(json) {
                    runCatching {
                        container.smartLists.query(SmartListDefEntity("", scopeRootId = editing?.scopeRootId, filterJson = json, sortJson = null, homeParentId = null, applyOnCreateJson = null))
                            .map<List<NodeEntity>, Int?> { it.size }
                    }.getOrDefault(flowOf(null))
                }.collectAsState(initial = null)
                count?.let { n ->
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$n", fontFamily = YantraText, fontSize = YantraType.title, fontWeight = FontWeight.W800, color = y.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (n == 1) "task matches now" else "tasks match now",
                            fontFamily = YantraText, fontSize = YantraType.meta, color = y.textMuted,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }

                Group("Sort by") {
                    Chips {
                        SelectChip(if (editing != null) "As it is" else "Automatic", sort == null, size = ChipSize.Small) { sort = null }
                        SortChoice.entries.forEach { c -> SelectChip(c.label, sort == c, size = ChipSize.Small) { sort = c } }
                    }
                }

                if (lists.isNotEmpty()) {
                    Group("New tasks land in") {
                        Tile(Modifier.clickable(role = Role.Button) { pickingHome = !pickingHome }) {
                            Words(listOf(names.list(homeId.orEmpty()) ?: "Choose a list"))
                            if (pickingHome) {
                                Spacer(Modifier.height(12.dp))
                                Chips {
                                    lists.forEach { l ->
                                        SelectChip(names.list(l.id).orEmpty(), homeId == l.id, size = ChipSize.Small) { homeId = l.id; pickingHome = false }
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

/** The orders worth offering. Anything else a rule was saved with is kept by leaving this unset. */
private enum class SortChoice(val label: String, val spec: SortSpec) {
    DUE("Due date", SortSpec(SortBy.PROP_DATE, BuiltIns.DUE_DEF_ID)),
    DEADLINE("Deadline", SortSpec(SortBy.PROP_DATE, BuiltIns.DEADLINE_DEF_ID)),
    TITLE("Title", SortSpec(SortBy.TITLE)),
    NEWEST("Newest first", SortSpec(SortBy.CREATED, desc = true)),
    OLDEST("Oldest first", SortSpec(SortBy.CREATED)),
}

/** Whole rules to begin from — each fills the form in place; nothing is saved until Save. */
private enum class Starter(val label: String) {
    TODAY("Due today"),
    WEEK("This week"),
    OVERDUE("Overdue"),
    HIGH("High priority"),
    MINE("Assigned to me"),
    ALL("All open tasks");

    fun form(priorities: List<String>): RuleForm = when (this) {
        TODAY -> RuleForm(lines = listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)))
        WEEK -> RuleForm(lines = listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.IN, span = Span.THIS_WEEK)))
        OVERDUE -> RuleForm(lines = listOf(Line.Date(BuiltIns.DUE_DEF_ID, DateOp.OVERDUE)))
        HIGH -> RuleForm(lines = listOf(Line.Priority(PriorityOp.IS, priorities.take(1))))
        MINE -> RuleForm(lines = listOf(Line.Assignee(Who.ME)))
        ALL -> RuleForm()
    }
}

/** One of each kind of line, as it is when first added: already a sensible condition, not a blank. */
private enum class Adder(val label: String) {
    DUE("Due"), DEADLINE("Deadline"), PRIORITY("Priority"), ASSIGNEE("Assignee"), LABEL("Label"), LIST("List"),
    TITLE("Title"), SUBTASKS("Subtasks"), TIME("Time spent"), STATUS("Started");

    fun make(priorities: List<String>): Line = when (this) {
        DUE -> Line.Date(BuiltIns.DUE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)
        DEADLINE -> Line.Date(BuiltIns.DEADLINE_DEF_ID, DateOp.ON_OR_BEFORE, DayRef.TODAY)
        PRIORITY -> Line.Priority(PriorityOp.IS, priorities.take(1))
        ASSIGNEE -> Line.Assignee(Who.ME)
        LABEL -> Line.Labels(Pick.ANY)
        LIST -> Line.Lists(Pick.ANY)
        TITLE -> Line.Title()
        SUBTASKS -> Line.Subtasks(SubtaskOp.HAS)
        TIME -> Line.Time(TimeOp.SOME)
        STATUS -> Line.Started(true)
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

@Composable
private fun LineHead(line: Line, names: RuleNames, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Words(line.words(names), Modifier.weight(1f).clickable(role = Role.Button, onClick = onOpen))
        Box(
            Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Remove this condition", onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) { YantraIcon(YantraMark.Close, size = YantraIcons.Small, tint = Yantra.colors.textMuted, contentDescription = "Remove") }
    }
}

@Composable
private fun LineTile(
    line: Line,
    names: RuleNames,
    isOpen: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    editor: @Composable () -> Unit,
) {
    Tile {
        LineHead(line, names, onOpen, onRemove)
        // A clause with no editor has nothing to open into; it can be read and it can be removed.
        if (isOpen && line !is Line.Raw) {
            Spacer(Modifier.height(14.dp))
            editor()
        }
    }
}

/** Several lines that combine the other way from the rule, drawn as one tile so they read as one condition. */
@Composable
private fun GroupTile(
    group: Line.Group,
    index: Int,
    match: Match,
    names: RuleNames,
    priorities: List<String>,
    open: List<Int>?,
    onOpen: (List<Int>) -> Unit,
    onRemove: (List<Int>) -> Unit,
    onAdd: (Line) -> Unit,
    editor: @Composable (List<Int>, Line) -> Unit,
) {
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(match.label, Modifier.weight(1f))
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Remove this group") { onRemove(listOf(index)) },
                contentAlignment = Alignment.Center,
            ) { YantraIcon(YantraMark.Close, size = YantraIcons.Small, tint = Yantra.colors.textMuted, contentDescription = "Remove group") }
        }
        group.lines.forEachIndexed { j, line ->
            val path = listOf(index, j)
            Spacer(Modifier.height(6.dp))
            LineHead(line, names, { onOpen(path) }, { onRemove(path) })
            if (open == path && line !is Line.Raw) {
                Spacer(Modifier.height(10.dp))
                editor(path, line)
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Chips {
            listOf(Adder.DUE, Adder.PRIORITY, Adder.ASSIGNEE, Adder.LABEL, Adder.LIST, Adder.STATUS).forEach { a ->
                SelectChip(a.label, selected = false, size = ChipSize.Small, mark = YantraMark.Add) { onAdd(a.make(priorities)) }
            }
        }
    }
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
            is Line.Labels -> LabelEditor(line, labels, onCreateLabel, onChange)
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
    if (calendar) {
        MonthGrid(day.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) { onPick(DayRef.on(it)); calendar = false }
    }
}

/** One month, Monday first as everywhere in the app; the chosen day filled, today in the accent's ink. */
@Composable
private fun MonthGrid(chosen: LocalDate?, onPick: (LocalDate) -> Unit) {
    val y = Yantra.colors
    val today = remember { LocalDate.now() }
    var month by remember { mutableStateOf(YearMonth.from(chosen ?: today)) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
                Modifier.weight(1f),
                fontFamily = YantraText, fontSize = YantraType.label, fontWeight = FontWeight.W700, color = y.textPrimary,
            )
            listOf(YantraMark.Back to -1L, YantraMark.Forward to 1L).forEach { (mark, step) ->
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button) { month = month.plusMonths(step) },
                    contentAlignment = Alignment.Center,
                ) { YantraIcon(mark, size = YantraIcons.Small, tint = y.textSecondary, contentDescription = if (step < 0) "Earlier month" else "Later month") }
            }
        }
        Row {
            DayOfWeek.entries.forEach { w ->
                Text(
                    w.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                    Modifier.weight(1f), textAlign = TextAlign.Center,
                    fontFamily = YantraText, fontSize = YantraType.caption, fontWeight = FontWeight.W700, color = y.textDim,
                )
            }
        }
        val lead = month.atDay(1).dayOfWeek.value - 1
        val cells = lead + month.lengthOfMonth()
        for (week in 0 until (cells + 6) / 7) {
            Row {
                for (col in 0 until 7) {
                    val n = week * 7 + col - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (n in 1..month.lengthOfMonth()) {
                            val date = month.atDay(n)
                            val on = date == chosen
                            Box(
                                Modifier.fillMaxSize().clip(CircleShape)
                                    .background(if (on) y.accent else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable(role = Role.Button) { onPick(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$n",
                                    fontFamily = YantraText, fontSize = YantraType.label,
                                    fontWeight = if (on || date == today) FontWeight.W800 else FontWeight.W500,
                                    color = when { on -> y.onAccent; date == today -> y.accentText; else -> y.textPrimary },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Labels, each once, as chips that wrap.
 *
 * Once, because a tag that exists in three workspaces is three rows and one tag
 * ([LabelCanon.distinct]); the old picker listed all three. And on the page, which scrolls — the
 * old one was a fixed column in a dialog, and past a screenful the rest could not be reached.
 */
@Composable
private fun LabelEditor(
    line: Line.Labels,
    labels: List<LabelEntity>,
    onCreateLabel: suspend (String) -> LabelEntity,
    onChange: (Line) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val tags = remember(labels) { LabelCanon.distinct(labels) }
    var find by remember { mutableStateOf("") }
    fun has(l: LabelEntity) = line.ids.any { LabelCanon.sameTag(it, l.id) }

    Chips { Pick.entries.forEach { p -> Small(p.label, line.pick == p) { onChange(line.copy(pick = p)) } } }
    FindAndPick(
        items = tags,
        name = { it.name },
        key = { LabelCanon.key(it) },
        isOn = ::has,
        // Most recently touched first: a label you just made or used is the one you are after.
        recency = { it.updatedAt },
        noun = "label",
        onToggle = { l -> onChange(line.copy(ids = if (has(l)) line.ids.filterNot { LabelCanon.sameTag(it, l.id) } else line.ids + l.id)) },
        onMake = { wanted ->
            scope.launch {
                val made = runCatching { onCreateLabel(wanted) }.getOrNull() ?: return@launch
                onChange(line.copy(ids = line.ids + made.id))
            }
        },
    )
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
        chosen.forEach { Small(name(it), true) { onToggle(it) } }
        shelf.forEach { Small(name(it), false) { onToggle(it) } }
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
            color = y.accentText,
            modifier = Modifier
                .clip(RoundedCornerShape(YantraRadius.control))
                .clickable { all = !all }
                .padding(vertical = 6.dp),
        )
    }
}

/** At most this many options at rest, chosen ones included: two or three rows of chips on a phone. */
private const val SHELF = 8
