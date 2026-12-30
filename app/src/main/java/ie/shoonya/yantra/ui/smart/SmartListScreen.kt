package ie.shoonya.yantra.ui.smart

import ie.shoonya.yantra.ui.components.TopBar
import ie.shoonya.yantra.ui.components.NodeActionsMenu
import ie.shoonya.yantra.ui.components.RenameDialog
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.theme.label
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMenu
import ie.shoonya.yantra.ui.components.YantraMenuItem
import ie.shoonya.yantra.ui.components.sharedTitle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.components.ScreenTitle
import ie.shoonya.yantra.ui.components.PullToSync
import ie.shoonya.yantra.ui.components.TextFieldDialog
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.ComposedEmpty
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.ui.components.ListGroupRow
import ie.shoonya.yantra.ui.components.QuickAddBar
import ie.shoonya.yantra.ui.components.BottomBar
import ie.shoonya.yantra.ui.components.SwitchHereDialog
import ie.shoonya.yantra.ui.components.startedTaskIds
import ie.shoonya.yantra.ui.components.NavCircle
import androidx.compose.runtime.saveable.rememberSaveable
import ie.shoonya.yantra.ui.components.DoneSectionHeader
import ie.shoonya.yantra.ui.components.rememberSettledSections
import ie.shoonya.yantra.ui.node.TextualBlockRow
import ie.shoonya.yantra.ui.container
import androidx.compose.ui.graphics.Color
import ie.shoonya.yantra.ui.components.spine
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraText
import ie.shoonya.yantra.ui.theme.YantraMono
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.CompositionLocalProvider
import ie.shoonya.yantra.ui.components.LocalLinkOpener
import ie.shoonya.yantra.ui.components.LocalLinkResolver
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/** How far a row's content sits in from the row's own edge: room for the repository's spine. */
private val ROW_INSET = 14.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmartListScreen(nav: NavHostController, nodeId: String) {
    val vm: SmartListViewModel = viewModel(key = "smart-$nodeId") { SmartListViewModel(container(), nodeId) }
    val node by vm.node.collectAsStateWithLifecycle()
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val def by vm.def.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val chips by vm.chips.collectAsStateWithLifecycle()
    val origins by vm.origins.collectAsStateWithLifecycle()
    val rowContext by vm.rowContext.collectAsStateWithLifecycle()
    val pomoCounts by vm.pomoCounts.collectAsStateWithLifecycle()
    val childCounts by vm.childCounts.collectAsStateWithLifecycle()
    val completed by vm.completed.collectAsStateWithLifecycle()
    val brief by vm.brief.collectAsStateWithLifecycle()
    val y = Yantra.colors
    var activeId by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val absentWorkspaces by vm.absentWorkspaces.collectAsStateWithLifecycle()
    val linkTitles by vm.linkTitles.collectAsStateWithLifecycle()
    val assignable by vm.assignable.collectAsStateWithLifecycle()
    val defs by vm.defs.collectAsStateWithLifecycle()
    val labels by vm.labels.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .background(y.page),
    ) {
        // The header sits on the page, like everything under it. It was a band of its own colour
        // with a rounded foot and a hairline beneath: a box above the list, and a line to say
        // where the box ended. The name is large and the list starts lower; that is the edge.
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            // The one top bar: back, the pulse, and the view's one key.
            TopBar(
                onBack = { nav.popBackStack() },
                showTitle = false,
                actions = {
                // This button existed and did nothing. A smart view is defined entirely by its
                // rule, so the rule is what its menu has to reach — otherwise the only way to
                // change a view is to delete it and build another one from scratch.
                Box {
                    NavCircle(
                        mark = YantraMark.More,
                        contentDescription = "Options",
                        onClick = { menu = true },
                    )
                    NodeActionsMenu(
                        expanded = menu, onDismiss = { menu = false },
                        // Today's name is fixed — see SystemKey.isProtected.
                        onRename = { renaming = true }.takeUnless { ie.shoonya.yantra.data.db.SystemKey.isProtected(node?.systemKey) },
                        onDelete = null,
                        leading = { YantraMenuItem(text = "Edit rules", onClick = { menu = false; editingRule = true }) },
                    )
                }
                },
            ) {}
            Column(Modifier.padding(horizontal = 12.dp)) {
            // The star moves up into an eyebrow: it says what kind of page this is, which is
            // context, not part of the title.
            Row(
                Modifier
                    .padding(start = PAGE_MARGIN - 12.dp - 8.dp, top = 18.dp)
                    .clip(RoundedCornerShape(YantraRadius.control))
                    .clickable(onClickLabel = "Edit rules") { editingRule = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The view's own icon where it has been given one; Today and Inbox keep the mark.
                val own = node?.icon?.takeIf { node?.systemKey == null }
                // At a row's size, and the mark in the quiet ink: what kind of page this is is
                // context, not the person's effort (design-system C8, C18, C22).
                if (own != null) {
                    Text(own, fontSize = YantraType.row)
                } else {
                    YantraIcon(YantraMark.SmartList, size = YantraIcons.Small, tint = y.textMuted, contentDescription = null)
                }
                Spacer(Modifier.width(7.dp))
                // The rule in a few words, where "SMART VIEW" used to say only what kind of page
                // this is — the mark beside it already says that. The whole rule is on the rules
                // page, which pressing this opens.
                Text(
                    brief.ifBlank { "every task" },
                    fontSize = YantraType.section,
                    fontWeight = FontWeight.W600,
                    color = y.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ScreenTitle(
                // The row's words until the view itself is read, so the travelling name lands.
                node?.title ?: ie.shoonya.yantra.ui.components.TitleHints.of(
                    ie.shoonya.yantra.ui.components.titleKey(nodeId),
                ).orEmpty(),
                // The page margin, less the header's own inset: the name starts where the rows do.
                modifier = Modifier.padding(start = PAGE_MARGIN - 12.dp, end = PAGE_MARGIN - 12.dp, top = 14.dp)
                    // Where the view's row on Home grows into — see sharedTitle.
                    .sharedTitle(ie.shoonya.yantra.ui.components.titleKey(nodeId)),
            )
            }
        }
        // The SAME row a list page draws. Not a look-alike: this screen used to carry its own
        // read-only copy, which is how tap-to-edit ended up working on Inbox and not here. A task
        // is a task wherever it is shown; the only thing a screen decides is which tasks to put in
        // front of it — and the open half and the done half are not two different kinds of task,
        // which is why they are not two different blocks of code any more.
        val resolveLink: (String) -> String? = remember(linkTitles) { { id -> linkTitles[id] } }

        /**
         * What you have on the go, pinned to the top of whatever is open.
         *
         * These leave their sections rather than being highlighted where they sit. A row you have to
         * scroll to find is a row that can be scrolled away from, and the things you have actually
         * started are the ones a list should never be able to hide. The sort is stable, so the
         * started rows keep their order relative to each other and everything else keeps the order
         * the rule gave it.
         */
        val started = startedTaskIds()
        val ordered = remember(tasks, started) {
            if (started.isEmpty()) tasks else tasks.sortedByDescending { it.id in started }
        }

        /**
         * Which half each row is in, decided when this view was built rather than when a box is
         * tapped.
         *
         * `tasks` and `completed` are two queries, so ticking a row used to move it from one to the
         * other the instant the write landed: it left the place you were reading and reappeared
         * under DONE, and the strike animation played down there instead of under your finger. The
         * rule's own ordering does the same thing for a different reason — a row that stops being
         * urgent slides away mid-read. Both are the same complaint, so both are answered here: the
         * rows hold the arrangement they were drawn with, and re-sort the next time you open the
         * view. See [ie.shoonya.yantra.ui.components.settleSections].
         */
        val sections = rememberSettledSections(
            key = nodeId,
            live = remember(ordered, completed) { ordered + completed },
            idOf = { it.id },
            isDone = { it.done },
        )
        val settled = ie.shoonya.yantra.ui.components.rememberSettled(sections.todo.isNotEmpty() || sections.done.isNotEmpty())
        var doneExpanded by rememberSaveable(nodeId) { mutableStateOf(false) }

        @Composable
        fun SmartTaskRow(task: NodeEntity) {
            // The repository, as the spine — the same mark it is on the player, a widget row and a
            // block on the day. This view gathers tasks from every open repo and is ordered by what
            // is most pressing rather than by where things live, so it cannot group by repository;
            // an aggregated view carries its provenance on each row instead. Absent while a single
            // repository is open, when there is nothing to tell apart.
            // Two gates, asked in one place: `spineHue` reads whether the rule leaves the
            // repository varying *and* whether there is a hue to paint at all. Reading the hue
            // alone is how this surface and the list widget each grew their own answer.
            val spineInk = ie.shoonya.yantra.ui.components
                .spineHue(rowContext.grammar, origins[task.id])
                ?.let { y.label(it) }
            ListGroupRow(started = task.inProgress) {
                // A row here cannot be typed into, so a link in a title is collapsed and tappable —
                // and tapping it goes where it points rather than opening the task it sits on.
                Box(
                    Modifier
                        /* No stripe: the repository is the dot before the list name, as everywhere. */
                        .padding(horizontal = ROW_INSET)
                ) {
                CompositionLocalProvider(
                    LocalLinkOpener provides { id: String -> nav.navigate(Routes.node(id)) },
                    LocalLinkResolver provides resolveLink,
                    ie.shoonya.yantra.ui.components.LocalRowContext provides rowContext,
                ) {
                    TextualBlockRow(
                        child = task,
                        active = activeId == task.id,
                        onActivate = { activeId = task.id },
                        onFocusChange = { if (it) activeId = task.id },
                        // Caret hand-off belongs to a document, where blocks split and merge.
                        claimCaret = false,
                        onCaretClaimed = {},
                        // Nothing types here, so there is no Enter to split on and no Backspace
                        // to merge back with.
                        onSplit = { _, _ -> },
                        onMergeBack = {},
                        chips = chips[task.id].orEmpty(),
                        childCount = childCounts[task.id]?.first ?: 0,
                        ordinal = 0,
                        pomoCount = pomoCounts[task.id] ?: 0,
                        origin = origins[task.id],
                        autoFocus = false,
                        onAutoFocusConsumed = {},
                        onRename = {},
                        onToggleDone = { vm.setDone(task.id, it) },
                        onToggleInProgress = { vm.setInProgress(task.id, it) },
                        // Only tasks are gathered here, so there is no type to convert to.
                        onBecome = { _, _ -> },
                        onOpen = { nav.navigate(Routes.node(task.id)) },
                        // A smart list is a list: the row opens the task, it does not become a
                        // text field. Typing happens on the task's own page.
                        editable = false,
                        hasInside = childCounts[task.id]?.second == true,
                    )
                }
                }
            }
        }

        PullToSync(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // Less than the page margin by a row's own inset, so a row's glyph lands on the
                // margin — under the first letter of the view's name — and the repository's spine
                // sits in the margin beside it. What is not a row is given the difference back.
                contentPadding = PaddingValues(horizontal = PAGE_MARGIN - ROW_INSET, vertical = 10.dp),
            ) {
                // Before the results, because it is about whether to believe them. A rule may name
                // a workspace this device has not added — after a reinstall, most likely, since the
                // registry that lists them is device-local — and then it can only answer for the
                // repos present. Saying nothing would make a half-answer look like a whole one.
                if (absentWorkspaces.isNotEmpty()) {
                    item(key = "absent-workspaces") {
                        Box(Modifier.padding(horizontal = ROW_INSET)) { AbsentWorkspaces(absentWorkspaces) }
                    }
                }
                if (sections.todo.isEmpty() && sections.done.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.padding(horizontal = ROW_INSET)) { ComposedEmpty("Nothing matches right now") }
                    }
                } else if (sections.todo.isEmpty()) {
                    // Everything this view asked for is finished. Saying so beats "nothing matches",
                    // which would be true of the rule and wrong about the day.
                    item(key = "all-done") {
                        Box(Modifier.padding(horizontal = ROW_INSET)) { ComposedEmpty("All done here") }
                    }
                }
                // One card, hairline-divided: two elevation layers instead of rows floating on the
                // page. Corners are rounded only where the group actually ends.
                // Open first, then what you finished. Two cards rather than one run of rows: the done
                // half is not part of the rule's ordering — it is there because you did it today, not
                // because it still matches — and giving it its own surface says so.
                items(sections.todo, key = { it.id }) { task -> Box(arrives(settled)) { SmartTaskRow(task) } }

                // Collapsed until asked for: what is left is the list, what is finished is the
                // receipt, and the count on the header is usually the whole of what you wanted from
                // it.
                if (sections.done.isNotEmpty()) {
                    item(key = "done-header") {
                        // The list's padding plus ROW_INSET is the page margin, where a list page
                        // puts this header too.
                        Box(Modifier.padding(horizontal = ROW_INSET)) {
                            DoneSectionHeader(
                                count = sections.done.size,
                                expanded = doneExpanded,
                                onToggle = { doneExpanded = !doneExpanded },
                            )
                        }
                    }
                    if (doneExpanded) {
                        items(sections.done, key = { "done-" + it.id }) { task -> Box(arrives(settled)) { SmartTaskRow(task) } }
                    }
                }

                item(key = "bottom-spacer") { Spacer(Modifier.height(12.dp)) }
            }
        }

        // The now bar takes this slot whenever a session runs, and hands capture a key beside it.
        // A view with no home to add to still gets the bar: what is running is true of the app, not
        // of the list you happen to be looking at.
        BottomBar(
            // The body opens focus — where you commit to a length. The button beside it starts the
            // clock here and now. Two instruments, two targets.
            onOpenNow = { n ->
                nav.navigate(if (n.hasSession) Routes.FOCUS_CURRENT else Routes.focus(n.nodeId))
            },
            onToggleClock = { n -> vm.toggleClock(n.nodeId, n.title) },
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding(),
        ) { bottomPadding ->
            if (def?.homeParentId != null || def?.scopeRootId != null) {
                QuickAddBar(
                    labels = labels,
                    lists = lists.mapNotNull { it.title },
                    people = assignable,
                    findTasks = { q -> vm.linkTargets(q) },
                    resolveLinks = { t -> vm.linkIdsFor(t) },
                    onAdd = vm::addTask,
                    bottomPadding = bottomPadding,
                )
            }
        }
        val timingOccupied by vm.timing.occupied.collectAsStateWithLifecycle()
        timingOccupied?.let {
            SwitchHereDialog(
                runningTitle = it.byTitle,
                onConfirm = { vm.timing.confirm() },
                onDismiss = { vm.timing.dismiss() },
            )
        }
    }


    // The same sheet the list was created with, opened on the stored rule. Reusing it is the point:
    // an "edit" screen of its own would be a second place for the same decisions to be made
    // differently.
    if (editingRule) {
        def?.let { d ->
            SmartListBuilderSheet(
                initialName = node?.title.orEmpty(),
                defs = defs,
                labels = labels,
                lists = lists,
                workspaces = workspaces,
                onCreateLabel = vm::createLabel,
                onDismiss = { editingRule = false },
                onCreate = { newName, filter, sort, homeId ->
                    if (newName != node?.title && !ie.shoonya.yantra.data.db.SystemKey.isProtected(node?.systemKey)) vm.renameList(newName)
                    vm.updateRule(filter, sort, homeId)
                    editingRule = false
                },
                editing = d,
            )
        }
    }

    if (renaming) {
        RenameDialog(
            initial = node?.title.orEmpty(),
            onDismiss = { renaming = false },
            onRename = { vm.renameList(it); renaming = false },
        )
    }
}

/**
 * What this view cannot see.
 *
 * Deliberately not an error: nothing is broken and nothing is lost — the workspace is simply not on
 * this device, and adding it back is the whole fix. So it reads as a fact about the view's reach
 * rather than a failure, and it names the workspaces so the fix is obvious.
 */
@Composable
private fun AbsentWorkspaces(names: List<String>) {
    val y = Yantra.colors
    Text(
        // Already sentences — see absenceNotes, which knows the two different things to say.
        names.joinToString(" "),
        fontSize = YantraType.section,
        color = y.textSecondary,
        // A sentence on the page, not a box under it (design-system C8).
        lineHeight = 18.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = YantraSpace.m),
    )
}
