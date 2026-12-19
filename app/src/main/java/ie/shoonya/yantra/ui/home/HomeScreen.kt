package ie.shoonya.yantra.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.BAR_MARGIN
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.components.WordTabs
import ie.shoonya.yantra.ui.components.ComposedEmpty
import ie.shoonya.yantra.ui.components.PullToSync
import ie.shoonya.yantra.ui.components.NowPlayer
import ie.shoonya.yantra.ui.components.SwitchHereDialog
import ie.shoonya.yantra.ui.components.LocalNow
import ie.shoonya.yantra.ui.components.pressable
import androidx.compose.ui.text.input.VisualTransformation
import ie.shoonya.yantra.ui.components.CaptureSuggestions
import ie.shoonya.yantra.ui.components.rememberCaptureHighlight
import ie.shoonya.yantra.ui.components.YantraButton
import ie.shoonya.yantra.ui.components.ConfirmDialog
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.NavCircleSurface
import ie.shoonya.yantra.ui.components.ListGlyph
import androidx.compose.foundation.layout.requiredSize
import ie.shoonya.yantra.ui.components.YantraField
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.components.TextFieldDialog
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.theme.MonoBanner
import ie.shoonya.yantra.data.workspace.WorkspaceEntry
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraDisplay
import ie.shoonya.yantra.ui.theme.YantraMono
import ie.shoonya.yantra.ui.theme.YantraText
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import ie.shoonya.yantra.ui.smart.SmartListBuilderSheet
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material3.Switch
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import ie.shoonya.yantra.data.db.SystemKey
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import androidx.compose.foundation.combinedClickable
import java.time.LocalDateTime
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.data.format.ListIcon
import ie.shoonya.yantra.data.label.LabelPalette
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

private enum class CreateType(
    val label: String,
    val placeholder: String,
    val action: String,
    /** Its mark — ICONS.md §1. The chips here were words where every other chip bar is marked. */
    val mark: YantraMark,
) {
    TASK("Task", "New task", "Create task", YantraMark.Task),
    LIST("List", "New list", "Create list", YantraMark.List),
    GROUP("Group", "New group", "Create group", YantraMark.Group),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavHostController) {
    val vm: HomeViewModel = viewModel { HomeViewModel(container()) }
    val allLists by vm.allLists.collectAsStateWithLifecycle()
    val settled = ie.shoonya.yantra.ui.components.rememberSettled(allLists.isNotEmpty())
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val nodes by vm.topLevel.collectAsStateWithLifecycle()
    val counts by vm.counts.collectAsStateWithLifecycle()
    // A yes/no, not the session itself: the session ticks every second and Home only needs to
    // know whether one is running. Reading the tick redrew every list on the screen with it.
    val sessionRunning by vm.sessionRunning.collectAsStateWithLifecycle()
    val defs by vm.defs.collectAsStateWithLifecycle()
    val labels by vm.labels.collectAsStateWithLifecycle()
    val assignable by vm.assignable.collectAsStateWithLifecycle()

    var showCreate by remember { mutableStateOf(false) }
    // Home has two sides: the week, which is where the app opens, and the lists. Kept across
    // leaving and coming back, so opening a list and returning lands on the lists, not the week.
    var side by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(HomeSide.WEEK) }
    // Back from the lists goes to the week rather than out of the app: the week is the front of
    // Home, and the lists are one step in from it.
    androidx.activity.compose.BackHandler(enabled = side == HomeSide.LISTS) { side = HomeSide.WEEK }

    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = side.ordinal) { HomeSide.entries.size }
    LaunchedEffect(side) {
        if (pager.currentPage != side.ordinal) pager.animateScrollToPage(side.ordinal)
    }
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { side = HomeSide.entries[it] }
    }

    var showNewGroup by remember { mutableStateOf(false) }
    // Non-null while the smart-list builder is open, seeded with the name typed in step 1.
    var customSmartName by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<NodeEntity?>(null) }
    var deleting by remember { mutableStateOf<NodeEntity?>(null) }
    var movingNode by remember { mutableStateOf<NodeEntity?>(null) }

    // Views — the top of Home, the way a mail app puts its inboxes above its folders. Inbox and
    // Today first, then every other smart list. A view is somewhere you *look*, not somewhere tasks
    // live, so it sits above the lists that own them instead of taking a card-sized row in among
    // them — and it is always there, in the same place, without having to be pinned to get there.
    //
    // The local workspace's Inbox when there is one: that is where capture lands. Another repo's
    // Inbox stays in that repo's section.
    // Derived once per change of what it is derived from, not on every recomposition of Home —
    // which happens for things like a dialog opening or the pager settling.
    val shape = remember(allLists, nodes) {
        val inbox = allLists.firstOrNull { it.systemKey == SystemKey.INBOX && it.workspaceId == "" }
            ?: allLists.firstOrNull { it.systemKey == SystemKey.INBOX }
        val today = allLists.firstOrNull { it.systemKey == SystemKey.TODAY }
        val views = listOfNotNull(inbox, today) +
            allLists.filter { it.type == NodeType.SMART_LIST && it.id != today?.id }
        val viewIds = views.mapTo(HashSet()) { it.id }

        val groups = nodes.filter { it.type == NodeType.GROUP }
        val ungrouped = allLists.filter { it.parentId == null && it.id !in viewIds }
        // Pinned is a choice now, not a type. It was "every ungrouped smart list", which meant the
        // section held exactly the two lists the app scaffolds and nothing you put there — and the one
        // thing you could not do to a pinned list was unpin it. A pinned list keeps its place in its
        // repository: pinning moves a list to the top, it does not put a copy there.
        val pinned = allLists.filter { it.pinned && it.id !in viewIds }
        val ungroupedLists = ungrouped.filter { it.type == NodeType.LIST }
        // Pinned excluded here too, for the same reason it is excluded from the repository sections:
        // a pinned list is at the top, and showing it again inside its group is the same list twice.
        val byGroup = allLists.filter { it.parentId != null && !it.pinned && it.id !in viewIds }.groupBy { it.parentId!! }
        val allRegularLists = allLists.filter { it.type == NodeType.LIST }
        HomeShape(views, viewIds, groups, ungroupedLists, pinned, byGroup, allRegularLists)
    }
    val views = shape.views
    val viewIds = shape.viewIds
    val groups = shape.groups
    val pinned = shape.pinned
    val ungroupedLists = shape.ungroupedLists
    val byGroup = shape.byGroup
    val allRegularLists = shape.allRegularLists
    val y = Yantra.colors

    // Lists that OWN their tasks only. A smart list re-counts tasks that already live in one of
    // these, so summing every entry would tally the same task twice now that smart lists carry
    // counts too — the header would read 17 open where 13 tasks exist.
    val openCount = allRegularLists
        .mapNotNull { counts[it.id] }
        .sumOf { (it.total - it.doneCount).coerceAtLeast(0) }
    // The list whose colour is being chosen — the colour law, as remade.
    var colouring by remember { mutableStateOf<NodeEntity?>(null) }
    val booked by vm.bookedMinutes.collectAsStateWithLifecycle()
    val next by vm.nextToday.collectAsStateWithLifecycle()

    // Which repository each list came from, as a word and a hue — the one resolver in AppContainer,
    // so Home does not derive a colour of its own. Both maps are empty while a single workspace is
    // open, and then the row says nothing about a distinction there is nothing to distinguish.
    //
    // Keyed on the live workspace list, not remembered once: both resolvers answer from what is
    // open *now*, and Home can be composed before seeding has opened the linked repositories, or
    // outlive a repository being linked or forgotten. A snapshot then headed nothing by repository
    // for the rest of the process.
    val app = ie.shoonya.yantra.ui.appContainer()
    val spaceNames = remember(workspaces) { app.workspaceNames() }
    val spaceHues = remember(workspaces) { app.workspaceColours() }
    // One section per open repository, in registry order (the local one first), or a single
    // untitled-by-repo section when there is only one and the split would say nothing. A null id
    // means "everything", which is also the safety net for a list whose repository has since been
    // closed — it lands in a section rather than vanishing off the screen.
    val sections: List<Pair<String?, String>> = remember(spaceNames, allLists) {
        if (spaceNames.size < 2) listOf(null to "Lists")
        else {
            val known = spaceNames.keys
            val strays = allLists.map { it.workspaceId }.filterNot { it in known }.distinct()
            spaceNames.map { (id, name) -> id as String? to name } + strays.map { it as String? to "Workspace" }
        }
    }

    // Remembered so the rows below are handed the same lambda across recompositions that did not
    // change the counts — a fresh one each time is a fresh parameter, and skips nothing.
    val renderRow: @Composable (NodeEntity) -> Unit = remember(counts, nav, vm) { { node ->
        val smart = node.type == NodeType.SMART_LIST
        val c = counts[node.id]
        HomeRow(
            node = node,
            // Every list says where it stands. "Updates live" described the machinery instead —
            // true of a smart list, but it is not what you came to the row to find out, and it
            // left the one genuinely useful number missing from half the lists on the screen.
            subtitle = when {
                c == null || c.total == 0 -> ""
                c.total == c.doneCount -> "done"
                else -> "${c.total - c.doneCount}"
            },
            smart = smart,
            fraction = if (c == null || c.total == 0) 0f else c.doneCount.toFloat() / c.total,
            showCompass = (c?.total ?: 0) > 0,
            grouped = node.parentId != null,
            pinned = node.pinned,
            onClick = { nav.navigate(if (smart) Routes.smart(node.id) else Routes.node(node.id)) },
            onTogglePin = { vm.setPinned(node.id, !node.pinned) },
            onRename = { renaming = node },
            onDelete = { deleting = node },
            onMove = { movingNode = node },
            onColour = { colouring = node },
        )
    } }

    Scaffold(
        containerColor = y.page,
        bottomBar = {
            // One dock, two rows — see NowDock. Home's keys and whatever is running are the same
            // object at the foot of the screen, not a panel parked on top of a bar.
            ie.shoonya.yantra.ui.components.NowDock {
                // The same bar as every other screen, above the strip rather than replacing it —
                // Home's capture is already a key in that strip (the cog), so there is nothing here
                // for the now bar to take.
                // Tick-free — the clock is a leaf inside the player.
                val stack = ie.shoonya.yantra.ui.components.stillStack()
                NowPlayer(
                    stack = stack,
                    onOpen = { n ->
                        nav.navigate(
                            if (n.hasSession) Routes.FOCUS_CURRENT else Routes.focus(n.nodeId)
                        )
                    },
                    onToggleClock = { n -> vm.toggleClock(n.nodeId, n.title) },
                )
                // Only when there is a player above them to be separated from.
                if (stack.isNotEmpty()) ie.shoonya.yantra.ui.components.NowDockSeam()
                val timingOccupied by vm.timing.occupied.collectAsStateWithLifecycle()
                timingOccupied?.let {
                    SwitchHereDialog(
                        runningTitle = it.byTitle,
                        onConfirm = { vm.timing.confirm() },
                        onDismiss = { vm.timing.dismiss() },
                    )
                }
                HomeDock(
                    // The page the pager is mostly on, which flips at the half-way point of a
                    // drag — so the tab follows the finger rather than waiting for the settle.
                    side = HomeSide.entries[pager.currentPage],
                    onSide = { side = it },
                    onCreate = { showCreate = true },
                    onStats = { nav.navigate(Routes.STATS) },
                    onCalendar = { nav.navigate(Routes.CALENDAR) },
                )
            }
        },
    ) { padding ->
        // The two sides cross over rather than swap in one frame: Week and Lists are two views of
        // the same work, and a fifth of a second of fade says so.
        // The two sides are two pages of one pager: they sit side by side and move with the finger
        // one to one, and let go they settle with the pager's own fling. Left from the week to the
        // lists, right back. A task's swipe is rightward only and claims its gesture first, so it
        // never turns the page; the Lists side has no tasks, so right is free there. The date
        // strip claims its own sideways turn first too. The tabs and Back move the pager; the
        // pager, once settled, is what says which side we are on.
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            key = { it },
        ) { page ->
        val shown = HomeSide.entries[page]
        if (shown == HomeSide.WEEK) {
            WeekHome(
                nav = nav,
                openCount = openCount,
                bookedMinutes = booked,
                // The insets are spent here, so the list's own keyboard padding is what is left of
                // the keyboard above the dock rather than the whole of it.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
            )
        } else
        PullToSync(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = PAGE_MARGIN),
            ) {
                item(key = "greet") {
                    Greeting(
                        openCount = openCount,
                        bookedMinutes = booked,
                        onSettings = { nav.navigate(Routes.SETTINGS) },
                        // This side is named for what it holds. The time of day belongs to the
                        // week, which is the side you arrive on.
                        headline = "Lists",
                    )
                }
                // Search lives under the name of the side you go looking on, shaped like the field
                // it opens into. It was a fourth key in the dock, and the dock is for the two places
                // you go and the one thing you make — a fourth made it a toolbar.
                item(key = "search") { SearchEntry(onClick = { nav.navigate(Routes.SEARCH) }) }

                // The session used to be reported twice on this screen — a card up here and,
                // now, the bar at the bottom. One running task, one treatment: the card goes, and
                // what it alone could show (a commitment's countdown and how much of it is spent)
                // stays on the focus screen, one tap away through the bar.

                // The app has an empty state, with its own mark and an action, and until now used it
                // on one screen out of five — not this one, which is the first screen anyone sees.
                if (views.isNotEmpty()) {
                    items(views, key = { "view-" + it.id }) { node ->
                        Box(arrives(settled)) {
                        val c = counts[node.id]
                        ViewRow(
                            node = node,
                            // Open work, the one number a view is looked at for. Nothing when
                            // there is none: an empty view says so by having no badge.
                            open = c?.let { (it.total - it.doneCount).coerceAtLeast(0) } ?: 0,
                            onClick = {
                                nav.navigate(
                                    if (node.type == NodeType.SMART_LIST) Routes.smart(node.id)
                                    else Routes.node(node.id)
                                )
                            },
                            onColour = { colouring = node },
                            // Today and Inbox are fixed: never renamed, never deleted — see SystemKey.
                            onRename = if (SystemKey.isProtected(node.systemKey)) null else ({ renaming = node }),
                            onDelete = if (SystemKey.isProtected(node.systemKey)) null else ({ deleting = node }),
                        )
                                            }
}
                }
                // NEXT — HOME_UI.md §6. Above PINNED, today only, gone when there is nothing left.
                //
                // **Under the views, not over them.** It sat between the greeting and Inbox, and the
                // views have no header of their own — so Inbox and Today read as more rows of NEXT,
                // and every time an event came up they moved down a row to make room for it. The
                // views are the fixed part of Home and hold the top; the contextual part comes after
                // them, where its own header is what separates the two.
                //
                // This gives Home the symmetry it lacked: NEXT at the top is what is coming, the
                // now player at the bottom is what you are on. Both contextual, both vanish empty.
                next?.let { event ->
                    item(key = "next-header") { SectionHeader("Next") }
                    item(key = "next-row") {
                        NextRow(
                            event = event,
                            // Neutral while a session runs — HOME_UI.md §7. Two accented things at
                            // opposite ends of the screen signal two kinds of urgency at once, and
                            // the one you are *in* should win. The row stays, because what is
                            // coming is exactly what you need while overrunning.
                            accented = !sessionRunning,
                            // The task, not the sitting — see EventWithTitle.displayTarget.
                            // A sitting has no page worth opening, and this opened one:
                            // a header reading "Untitled" for the thing the row above it
                            // had just named correctly.
                            onClick = { nav.navigate(Routes.node(event.displayTarget)) },
                        )
                    }
                }

                if (pinned.isEmpty() && ungroupedLists.isEmpty() && groups.isEmpty() && views.isEmpty()) {
                    item(key = "empty") {
                        ComposedEmpty(
                            "Nothing here yet",
                            action = "Make a list",
                            onAction = { showCreate = true },
                        )
                    }
                }
                if (pinned.isNotEmpty()) {
                    item(key = "smart-header") { SectionHeader("Pinned") }
                    items(pinned, key = { "pinned-" + it.id }) { node ->
                        Box(arrives(settled)) {
                        renderRow(node)
                                            }
}
                }
                // Lists under the repository they belong to, and groups nested inside it.
                //
                // Said once instead of on every row. The workspace *replaces* the "Lists" heading
                // rather than sitting above it, so the screen gains a fact and no depth: it was
                // LISTS → group → row and it is PERSONAL → group → row. This is the shape every
                // app with more than one account converges on — Todoist's team workspaces, Notion's
                // teamspaces, an account section in Notes and in Mail — and it holds here for the
                // reason it holds there: a list belongs to exactly one repository, so the grouping
                // is a fact about the data rather than a view someone chose.
                //
                // **Pinned is deliberately not grouped.** A smart list's rule spans every open repo
                // unless it names one, so it has no repository to sit under, and heading it with a
                // repo name would be a claim the rule contradicts. It goes on top, ungrouped, which
                // is where All Inboxes sits in Mail and All Notes in Notes.
                //
                // With a single repository open there is nothing to tell apart, so it goes back to
                // being one section called "Lists".
                sections.forEach { (id, name) ->
                    // Lists and groups **in one rank order**, not lists-then-groups.
                    //
                    // They were rendered as two buckets, which put every group at the bottom of its
                    // repository however you had arranged them — the ordering you dragged into
                    // place was thrown away on the way to the screen. A group is a sibling of a
                    // top-level list: `topLevel()` already returns both in rank order, and the only
                    // thing that had to change is not taking them apart again.
                    // Smart lists are in here now, which they were not before.
                    //
                    // They used to live only under Pinned, and Pinned used to be "every ungrouped
                    // smart list" — so the two were the same set and nothing was lost. Now that
                    // pinning is a choice, an unpinned smart list needs somewhere to be or the act
                    // of unpinning would delete it from the screen. It sits under the repository it
                    // was made in, which is the one its `workspace_id` names.
                    //
                    // The old note here said a smart list has no repository to sit under, because
                    // its rule may span all of them. True of what it *matches*, and not of where it
                    // *is*: the page is a file in one repo, it syncs with that repo, and it goes
                    // when that repo is forgotten. Pinned stays ungrouped on top, which is the part
                    // of that argument that was about the reach of a rule.
                    // **Pinned lists are not repeated here.** They were, briefly, on the reasoning
                    // that a pinned message is still in its thread — so Today and High Priority
                    // appeared under PINNED and again under PERSONAL, two rows apart, identical
                    // down to the count. On a screen this short that does not read as "also filed
                    // here", it reads as the app showing you the same list twice. Pinning moves a
                    // list to the top; it does not clone it.
                    val entries = nodes.filter {
                        (it.type == NodeType.LIST || it.type == NodeType.GROUP ||
                            it.type == NodeType.SMART_LIST) &&
                            !it.pinned &&
                            it.id !in viewIds &&
                            (id == null || it.workspaceId == id)
                    }
                    if (entries.isEmpty()) return@forEach
                    item(key = "ws-$id") {
                        SectionHeader(
                            name,
                            // The heading is the legend the spine is read against — DESIGN.md §4.7.
                            // A hue is a glance and its name is right here, once.
                            ink = LabelPalette.byName(spaceHues[id])
                                ?.let { Color(LabelPalette.display(it.light, y.isDark)) },
                        )
                    }
                    entries.forEach { node ->
                        if (node.type != NodeType.GROUP) {
                            item(key = node.id) { Box(arrives(settled)) { renderRow(node) } }
                            return@forEach
                        }
                        item(key = "g-${node.id}") {
                            GroupBanner(
                                title = node.title.orEmpty().ifBlank { "Untitled group" },
                                count = byGroup[node.id]?.size ?: 0,
                                collapsed = node.collapsed,
                                onToggle = { vm.setCollapsed(node.id, !node.collapsed) },
                                onRename = { renaming = node },
                                onDelete = { deleting = node },
                            )
                        }
                        if (!node.collapsed) {
                            val kids = byGroup[node.id].orEmpty()
                            items(kids, key = { it.id }) { kid ->
                                Box(arrives(settled)) {
                                renderRow(kid)
                                                            }
}
                        }
                    }
                }

                item(key = "bottom-spacer") { Spacer(Modifier.height(24.dp)) }
            }
        }
        }
    }

    if (showCreate) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showCreate = false },
            sheetState = sheetState,
            containerColor = y.cardBg,
        ) {
            CreatePanel(
                allLabels = labels,
                listNames = allRegularLists.mapNotNull { it.title },
                workspaces = workspaces,
                defaultWorkspaceId = vm.defaultWorkspaceId,
                people = assignable,
                findTasks = { q -> vm.linkTargets(q) },
                resolveLinks = { t -> vm.linkIdsFor(t) },
                onCreate = { type, name, makeSmart, wsId ->
                    when (type) {
                        CreateType.TASK -> vm.quickAddTask(name) { id -> nav.navigate(Routes.node(id)) }
                        CreateType.LIST -> {
                            if (makeSmart) customSmartName = name
                            else vm.createListThen(name, wsId) { id -> nav.navigate(Routes.node(id)) }
                        }
                        CreateType.GROUP -> vm.createGroup(name, wsId)
                    }
                    showCreate = false
                },
            )
        }
    }

    customSmartName?.let { seedName ->
        SmartListBuilderSheet(
            initialName = seedName,
            defs = defs,
            labels = labels,
            lists = allRegularLists,
            workspaces = workspaces,
            onCreateLabel = vm::createLabel,
            onDismiss = { customSmartName = null },
            onCreate = { name, filter, sort, homeId ->
                vm.createSmartList(name, filter, sort, homeId)
                customSmartName = null
            },
        )
    }
    if (showNewGroup) {
        TextFieldDialog(
            title = "New group",
            confirmLabel = "Create",
            placeholder = "Group name — e.g. Work",
            onDismiss = { showNewGroup = false },
            // No picker here — a bare text dialog. It lands in the default workspace, and the
            // create sheet is where the choice is offered.
            onConfirm = { vm.createGroup(it, vm.defaultWorkspaceId); showNewGroup = false },
        )
    }
    colouring?.let { node ->
        // Re-read from the live list on every recomposition rather than held in `colouring`.
        // The sheet applies each tap immediately and stays open, so a captured copy would show the
        // grid and the colour row disagreeing with the row behind them the moment anything was
        // picked.
        val live = allLists.firstOrNull { it.id == node.id } ?: node
        ListLookDialog(
            icon = live.icon,
            color = live.color,
            smart = live.type == NodeType.SMART_LIST,
            onIcon = { emoji -> vm.setListIcon(live.id, emoji) },
            onColour = { name -> vm.setListColor(live.id, name) },
            onDismiss = { colouring = null },
        )
    }

    movingNode?.let { node ->
        MoveToGroupDialog(
            // Only groups from this list's own repository — the rule Todoist arrived at for the
            // same shape (a folder is scoped to one workspace, and cannot span two).
            //
            // It offered every group before, and `moveToGroup` only reparents: it does not move a
            // node between repositories. So a Personal list could be given a v2-tasks parent, and
            // the parent id it then carried does not exist in Personal's files — the group is
            // unresolvable on any device that has not added v2-tasks. It was a broken write before
            // Home grouped by repository; grouping is what makes it visible.
            groups = groups.filter { it.workspaceId == node.workspaceId },
            currentGroupId = node.parentId,
            onDismiss = { movingNode = null },
            onPick = { groupId -> vm.moveToGroup(node.id, groupId); movingNode = null },
            onNewGroup = { movingNode = null; showNewGroup = true },
        )
    }
    renaming?.let { node ->
        TextFieldDialog(
            title = "Rename",
            confirmLabel = "Save",
            initial = node.title.orEmpty(),
            onDismiss = { renaming = null },
            onConfirm = { vm.rename(node.id, it); renaming = null },
        )
    }
    deleting?.let { node ->
        ConfirmDialog(
            title = "Delete \"${node.title.orEmpty()}\"?",
            body = when (node.type) {
                NodeType.SMART_LIST -> "The smart list view is removed. Tasks it shows live elsewhere and aren't deleted."
                NodeType.GROUP -> "The group is removed. Its lists move back to the top level — nothing is deleted."
                else -> "The list and everything inside it will be deleted."
            },
            onDismiss = { deleting = null },
            onConfirm = {
                if (node.type == NodeType.GROUP) vm.deleteGroup(node.id) else vm.delete(node.id)
                deleting = null
            },
        )
    }
}

/** The date as Home's first line says it, on both of its sides: "Saturday 19 Dec". */
internal val HOME_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMM")

/**
 * Choosing the colour a list wears.
 *
 * The same closed strip a label uses, and deliberately the same one: two palettes would mean two
 * vocabularies for the one idea, and the swatches are curated so a mark stays legible on warm paper
 * and on dark. "None" is first and is not a colour — it is how a list goes back to frame ink, which
 * has to be as easy to reach as any hue or the screen fills up with colour nobody chose.
 */
/**
 * How a list looks: its icon and its colour, in one sheet.
 *
 * **Reached by tapping the glyph itself**, which is the thing being changed. It was behind a long
 * press and a menu item called "Colour…", which is a fair place for a rename and the wrong place
 * for an appearance: nothing on the row suggested the mark was a control, so the feature existed
 * for whoever had already found it.
 *
 * **The list's own mark is the first cell, not the absence of a choice.** Somebody who wants the
 * drawn mark in a different colour is doing something completely ordinary, and if the only way to
 * say "no emoji" were to never touch the grid, then the moment you tried one emoji you could not
 * get back without knowing that Reset also clears the colour you were happy with. So the mark sits
 * in the grid, wearing the colour currently chosen, and is selected exactly when no emoji is.
 *
 * Every tap applies at once and the sheet stays open, because the two choices are judged together:
 * you pick an emoji, see it against the colour, and change the colour rather than guessing. Done
 * closes; there is nothing to confirm, since everything is already done.
 */
/** Home's lists, sorted into the places they are shown — derived in one remembered pass. */
private class HomeShape(
    val views: List<NodeEntity>,
    val viewIds: Set<String>,
    val groups: List<NodeEntity>,
    val ungroupedLists: List<NodeEntity>,
    val pinned: List<NodeEntity>,
    val byGroup: Map<String, List<NodeEntity>>,
    val allRegularLists: List<NodeEntity>,
)

@Composable
private fun ListLookDialog(
    icon: String?,
    color: String?,
    smart: Boolean,
    onIcon: (String?) -> Unit,
    onColour: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val y = Yantra.colors
    var typed by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Icon & colour") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionLabel("Icon")
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // The list's own mark, offered as a choice rather than left as the state you
                    // are in when you have not made one.
                    IconCell(selected = icon == null, onClick = { onIcon(null) }) {
                        ListGlyph(icon = null, color = color, smart = smart, size = 30.dp)
                    }
                    ListIcon.suggested.forEach { emoji ->
                        IconCell(selected = icon == emoji, onClick = { onIcon(emoji) }) {
                            Text(emoji, fontSize = 20.sp)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                // The escape hatch from a curated set. Forty is enough for almost everybody and is
                // wrong for somebody, and the somebody is the person whose list is about a thing
                // nobody anticipated.
                Text(
                    "Or type one — your keyboard's emoji tab, or any character",
                    color = y.textMuted,
                    fontSize = YantraType.meta,
                )
                Spacer(Modifier.height(8.dp))
                YantraField(
                    value = typed,
                    onValue = { entered ->
                        typed = entered
                        // Applied as it is typed, so the grid selection and the row behind the
                        // sheet both answer immediately. Cleaned to one character on the way in —
                        // see ListIcon.
                        ListIcon.clean(entered)?.let(onIcon)
                    },
                    placeholder = "🙂",
                )

                Spacer(Modifier.height(20.dp))
                SectionLabel("Colour")
                Spacer(Modifier.height(2.dp))
                Text(
                    if (icon != null) "Sits behind the emoji" else "Colours the mark",
                    color = y.textMuted,
                    fontSize = YantraType.meta,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Frame ink, shown as a swatch so "no colour" is a choice on the same row as
                    // the colours rather than a link underneath them.
                    ColourDot(
                        colour = y.checkOutline,
                        selected = color == null,
                        onClick = { onColour(null) },
                    )
                    LabelPalette.swatches.forEach { swatch ->
                        ColourDot(
                            colour = Color(LabelPalette.display(swatch.light, y.isDark)),
                            selected = color.equals(swatch.name, ignoreCase = true),
                            onClick = { onColour(swatch.name) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            TextButton(
                onClick = { typed = ""; onIcon(null); onColour(null) },
            ) { Text("Reset") }
        },
    )
}

/** One cell of the icon grid. The ring says which is on, exactly as [ColourDot]'s does. */
@Composable
private fun IconCell(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val y = Yantra.colors
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(
                if (selected) 2.dp else 0.dp,
                if (selected) y.textPrimary else Color.Transparent,
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

@Composable
private fun ColourDot(colour: Color, selected: Boolean, onClick: () -> Unit) {
    val y = Yantra.colors
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            // The ring says which one is on. It is drawn outside the fill rather than over it, so
            // the swatch is still the colour you are judging.
            .border(if (selected) 2.dp else 0.dp, if (selected) y.textPrimary else Color.Transparent, CircleShape)
            .padding(if (selected) 4.dp else 0.dp)
            .clip(CircleShape)
            .background(colour)
            .clickable(onClick = onClick),
    )
}

/**
 * The next thing today — HOME_UI.md §6.
 *
 * A row rather than a line in the band, because At-a-Glance-style information wants to be tappable
 * and DESIGN.md §6 says nothing in the band is. As a row it opens the event and sits in the same
 * grammar as PINNED and LISTS.
 */
@Composable
private fun NextRow(
    event: ie.shoonya.yantra.data.db.EventWithTitle,
    accented: Boolean,
    onClick: () -> Unit,
) {
    val y = Yantra.colors
    val ink = if (accented) y.accent else y.checkOutline
    val start = runCatching { LocalDateTime.parse(event.event.startLocal) }.getOrNull()
    val end = runCatching { LocalDateTime.parse(event.event.endLocal) }.getOrNull()
    val minutesAway = start?.let {
        java.time.Duration.between(LocalDateTime.now(), it).toMinutes()
    } ?: 0L
    Column {
        Row(
            // 8, not 11 — the same step the list rows took. The mark is 34dp tall, so the row is
            // still 50 and clear of the 48dp a finger needs; the space was doing nothing the mark's
            // own height was not already doing.
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A clock, not the calendar: this row is a time, and the calendar mark is Today's. Two
            // accented calendars a row apart read as one thing listed twice.
            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                YantraIcon(YantraMark.Clock, tint = ink)
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    // A sitting borrows its task's words — see EventWithTitle.displayTitle. This
                    // row read the event's own title, and a sitting has none, so the one place on
                    // Home that says what you are next expected at said "Untitled" for a task that
                    // was perfectly well named.
                    event.displayTitle.orEmpty().ifBlank { "Untitled" },
                    fontFamily = YantraDisplay, fontSize = YantraType.row, fontWeight = FontWeight.W500,
                    color = y.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        if (start != null && end != null) {
                            append(start.format(CLOCK_FMT))
                            append("–")
                            append(end.format(CLOCK_FMT))
                        }
                        // How long until it starts, inside the same window that promotes a Join
                        // control. Further out than that it is noise: you are not about to leave.
                        if (minutesAway in 1..MINUTES_BEFORE) append("  ·  in ${minutesAway}m")
                        else if (minutesAway <= 0L) append("  ·  now")
                    },
                    fontFamily = YantraMono, fontSize = YantraType.caption,
                    color = if (accented) y.accent else y.textMuted,
                )
            }
        }
    }
}

/** The window inside which "in 12m" is worth saying — the same one that promotes a Join control. */
private const val MINUTES_BEFORE = 30L

private val CLOCK_FMT: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("HH:mm")

/** "2h 20m", "45m" — how much of the day is already spoken for. */
internal fun bookedWords(minutes: Int): String =
    if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m".removeSuffix(" 0m")

/** The word for the hour you opened the app in. Yantra's one line of small talk. */
internal fun timeOfDayWord(hour: Int = LocalTime.now().hour): String = when (hour) {
    in 5..11 -> "Morning"
    in 12..16 -> "Afternoon"
    in 17..21 -> "Evening"
    else -> "Late one"
}

/**
 * The top of the Lists side: the date and what is open on one line, and one large word under it.
 *
 * The week side has the same first line — see [HomeTopLine] — and puts the month under it instead.
 */
@Composable
internal fun Greeting(
    openCount: Int,
    bookedMinutes: Int,
    onSettings: () -> Unit,
    headline: String,
) {
    val y = Yantra.colors
    val date = remember { LocalDate.now().format(HOME_DATE) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp)) {
        HomeTopLine(lead = date, openCount = openCount, bookedMinutes = bookedMinutes, onSettings = onSettings)
        Text(
            headline,
            fontFamily = YantraDisplay,
            fontSize = YantraType.hero,
            lineHeight = 38.sp,
            fontWeight = FontWeight.W800,
            letterSpacing = (-0.8).sp,
            color = y.textPrimary,
        )
    }
}

/**
 * Home's first line, on both of its sides: a few quiet words about now, and the way to Settings.
 *
 * [lead] is what the line opens with — the date on the Lists side, the greeting on the week side,
 * where the date is already said twice below it.
 *
 * **The pulse is drawn over the line, not laid out inside it.**
 *
 * It sat in this Row, and a Row shares its width out: the pill expanding took width from the
 * weighted text beside it, the text re-wrapped to fit what was left, the header grew a line taller,
 * and the whole screen moved down — every time a sync started, and back up when it finished. A
 * report that something is happening in the background must not rearrange the foreground; that is
 * the one thing it was built not to do.
 *
 * Chrome's shared header does not have the problem and does not need this: the pill eats a
 * flexible spacer there, and the title beside it is one line with an ellipsis, so nothing it takes
 * can make anything taller.
 */
@Composable
internal fun HomeTopLine(
    lead: String,
    openCount: Int,
    bookedMinutes: Int,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = Yantra.colors
    // What the app is doing with GitHub, when it is doing anything. It takes the count's place in
    // the line for as long as it lasts: a line says one thing at a time. It was a pill laid over
    // the end of this row, and on a long date the two were printed on top of each other.
    val network = ie.shoonya.yantra.ui.components.rememberNetworkNote()
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            // What the day costs, not how it is filed — HOME_UI.md §5.
            //
            // "across 2 lists" told you nothing you could not get by looking down the screen.
            // Booked hours is the one figure Home cannot otherwise show, and the only one that
            // makes tasks and events commensurable — which is this app's actual argument about
            // time. It rides on this line rather than one of its own.
            // The lead stays put; what follows it changes in place. A count rolls to its new value,
            // and the network word fades in over it and back out — never a jump of the whole line.
            val tail: Any = network?.substringBefore(' ')?.lowercase() ?: openCount
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$lead · ",
                    fontFamily = YantraText, fontSize = YantraType.row, fontWeight = FontWeight.W500, color = y.textMuted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                androidx.compose.animation.AnimatedContent(
                    targetState = tail,
                    transitionSpec = {
                        val a = initialState; val b = targetState
                        if (a is Int && b is Int) {
                            val up = b > a
                            (androidx.compose.animation.slideInVertically(tween(ie.shoonya.yantra.ui.components.ARRIVE_MS)) { h -> if (up) h / 2 else -h / 2 } +
                                androidx.compose.animation.fadeIn(tween(ie.shoonya.yantra.ui.components.ARRIVE_MS))) togetherWith
                                (androidx.compose.animation.slideOutVertically(tween(ie.shoonya.yantra.ui.components.LEAVE_MS)) { h -> if (up) -h / 2 else h / 2 } +
                                    androidx.compose.animation.fadeOut(tween(ie.shoonya.yantra.ui.components.LEAVE_MS)))
                        } else {
                            androidx.compose.animation.fadeIn(tween(ie.shoonya.yantra.ui.components.ARRIVE_MS)) togetherWith
                                androidx.compose.animation.fadeOut(tween(ie.shoonya.yantra.ui.components.LEAVE_MS))
                        }
                    },
                    label = "topLineTail",
                ) { shown ->
                    Text(
                        buildAnnotatedString {
                            when {
                                // The first word is the whole of it here: "syncing", "connecting".
                                shown is String -> withStyle(SpanStyle(color = y.accent, fontWeight = FontWeight.W600)) { append(shown) }
                                shown == 0 -> append("nothing open")
                                else -> {
                                    withStyle(SpanStyle(fontWeight = FontWeight.W800, color = y.textSecondary)) { append("$shown") }
                                    append(" open")
                                }
                            }
                        },
                        // Booked time is not said here any more: it belongs to a day, so it is said
                        // under Today (and on the Lists side, nowhere: that side is about lists).
                        fontFamily = YantraText, fontSize = YantraType.row, fontWeight = FontWeight.W500, color = y.textMuted,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            // The disc is the size every other screen draws it; the thing you press is 48dp. A
            // 48dp disc was the heaviest object at the top of a page that is otherwise words.
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Settings", onClick = onSettings),
                contentAlignment = Alignment.Center,
            ) {
                NavCircle(mark = YantraMark.Settings, contentDescription = "Settings")
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, ink: Color? = null) {
    // The workspace's mark beside its name: this is where the dot on every row is learned.
    Row(Modifier.padding(top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ink != null) {
            ie.shoonya.yantra.ui.components.WorkspaceDot(ink, size = 10.dp)
            Spacer(Modifier.width(7.dp))
        }
        SectionLabel(text, color = ink ?: Yantra.colors.textMuted)
    }
}

/**
 * A view at the top of Home: one line, its mark, its name, and how much is open in it.
 *
 * Deliberately lighter than a list row. A list row carries "4 of 11 done" because a list is where
 * the work lives and its progress is the point; a view is a way of looking at work that lives
 * elsewhere, and what you want from it before opening it is only whether there is anything there.
 */
@Composable
private fun ViewRow(
    node: NodeEntity,
    open: Int,
    onClick: () -> Unit,
    onColour: () -> Unit,
    /** Both null for Today and Inbox, which cannot be renamed or deleted. */
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    val y = Yantra.colors
    val mark = when (node.systemKey) {
        SystemKey.INBOX -> YantraMark.List
        SystemKey.TODAY -> YantraMark.Calendar
        else -> YantraMark.SmartList
    }
    val tint = node.color?.let { LabelPalette.byName(it) }
        ?.let { Color(LabelPalette.display(it.light, y.isDark)) }
        ?: y.accent
    Column {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(YantraRadius.control))
            .pressable(onClick = onClick, onLongClick = { menu = true })
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A view somebody made wears the icon they gave it, as a list does. Today and Inbox keep
        // their marks: those are how the two are recognised, on every phone.
        if (node.icon != null && node.systemKey == null) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                ListGlyph(node.icon, node.color, smart = true, modifier = Modifier.requiredSize(28.dp), size = 28.dp)
            }
        } else
        YantraIcon(mark, tint = tint, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            node.title.orEmpty().ifBlank { "Untitled" },
            fontFamily = YantraDisplay, fontSize = YantraType.row, fontWeight = FontWeight.W500,
            color = y.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // A number at the far edge, in the quiet ink every line keeps there. It was in a pill,
        // and a column of pills down the side of a list is a column of small boxes.
        if (open > 0) {
            Text("$open", fontSize = YantraType.meta, fontWeight = FontWeight.W500, color = y.textDim)
        }
        Box {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (onRename != null) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                }
                DropdownMenuItem(text = { Text(if (node.systemKey == null) "Icon and colour…" else "Colour…") }, onClick = { menu = false; onColour() })
                if (onDelete != null) {
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
    }
}

@Composable
private fun HomeRow(
    node: NodeEntity,
    subtitle: String,
    smart: Boolean,
    fraction: Float,
    showCompass: Boolean,
    grouped: Boolean,
    /** Whether this list currently sits at the top of Home, so the menu can offer the other one. */
    pinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onColour: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val y = Yantra.colors
    // One line, like a view above it and like every row in the app: the list's mark, its name,
    // and how much is open in it at the far edge in the quiet ink. It was two lines — the name and
    // "7 of 22 done" under it in a monospaced face — and a column of those read as a report.
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(YantraRadius.control))
                .pressable(onClick = onClick, onLongClick = { menu = true })
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ListGlyph(
                icon = node.icon,
                color = node.color,
                smart = smart,
                size = 26.dp,
                onClick = onColour,
                contentDescription = "Icon and colour",
            )
            Spacer(Modifier.width(12.dp))
            Text(
                node.title.orEmpty().ifBlank { "Untitled" },
                fontFamily = YantraDisplay, fontSize = YantraType.row, fontWeight = FontWeight.W500,
                color = y.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (subtitle.isNotEmpty()) {
                Text(subtitle, fontSize = YantraType.meta, fontWeight = FontWeight.W500, color = y.textDim)
            }
            Box {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (pinned) "Unpin from top" else "Pin to top") },
                        onClick = { menu = false; onTogglePin() },
                    )
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(
                        text = { Text("Icon & colour…") },
                        onClick = { menu = false; onColour() },
                    )
                    DropdownMenuItem(
                        text = { Text(if (grouped) "Move to another group…" else "Move to group…") },
                        onClick = { menu = false; onMove() },
                    )
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/**
 * A group of lists, inside the repository that owns it.
 *
 * **It is a heading, and it was louder than both its neighbours.** The Display face at 14.5/W700 in
 * full ink put it above the rows it heads (15/W500) in weight and far above the workspace heading
 * that contains it (11/W700, muted) — a child heading shouting over its parent. Three levels now
 * step down in the order they nest: the repository is tracked caps in its own hue, a group is a
 * quiet secondary line, a list row is the loudest thing because it is the thing you came for.
 *
 * **It folds, and remembers.** Every app with folders lets you collapse them, and the app already
 * had the machinery — `node.collapsed` with a deliberately device-local write, on the grounds that
 * whether a section is folded is about this screen and not about the work. A group on Home is that
 * exact case, so it reuses it rather than inventing a second kind of memory.
 *
 * The trailing overflow key is gone, for the reason HomeRow gave when it dropped its own: a column
 * of identical keys down the right edge. Tap folds, long-press is the menu — the same gesture the
 * rows beneath it already use, so there is one rule on this screen rather than two.
 */
@Composable
private fun GroupBanner(
    title: String,
    count: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val y = Yantra.colors
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onToggle, onLongClick = { menu = true })
                .padding(top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // One drawing at two rotations — see YantraMark.Up. The wedge is the fold's only
            // affordance now, so it is the one part of this line that is not muted into the paper.
            YantraIcon(
                if (collapsed) YantraMark.Forward else YantraMark.Down,
                size = YantraIcons.Small,
                tint = y.textMuted,
                contentDescription = if (collapsed) "Expand group" else "Collapse group",
            )
            Spacer(Modifier.width(7.dp))
            Text(
                title,
                fontFamily = YantraText,
                fontSize = YantraType.label,
                fontWeight = FontWeight.W600,
                color = y.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            // The count is what a folded group still has to say: it is the only thing left of it.
            Text("$count", fontFamily = YantraMono, fontSize = YantraType.dense, color = y.textDim)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
            DropdownMenuItem(text = { Text("Delete group") }, onClick = { menu = false; onDelete() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreatePanel(
    allLabels: List<ie.shoonya.yantra.data.db.LabelEntity>,
    listNames: List<String>,
    /** Every workspace on this device. One (or none) and the choice is not offered. */
    workspaces: List<WorkspaceEntry>,
    defaultWorkspaceId: String,
    /** Who `@` may name. Home captures into the Inbox, so this is Personal's roster. */
    people: List<String> = emptyList(),
    findTasks: suspend (String) -> List<ie.shoonya.yantra.data.db.NodeEntity> = { emptyList() },
    resolveLinks: suspend (String) -> Map<String, String> = { emptyMap() },
    onCreate: (CreateType, String, Boolean, String) -> Unit,
) {
    val y = Yantra.colors
    var type by remember { mutableStateOf(CreateType.TASK) }
    var text by remember { mutableStateOf(TextFieldValue()) }
    var makeSmart by remember { mutableStateOf(false) }
    var wsId by remember { mutableStateOf(defaultWorkspaceId) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Only a task is parsed, so only a task pays for these lookups.
    val linkDraft = if (type == CreateType.TASK) {
        ie.shoonya.yantra.data.format.Links.draft(text.text, text.selection.start)?.second
    } else null
    var taskMatches by remember { mutableStateOf<List<ie.shoonya.yantra.data.db.NodeEntity>>(emptyList()) }
    LaunchedEffect(linkDraft) { taskMatches = linkDraft?.let { findTasks(it) }.orEmpty() }
    var linkIds by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(text.text, type) {
        linkIds = if (type == CreateType.TASK) resolveLinks(text.text) else emptyMap()
    }

    val valid = text.text.isNotBlank()
    val actionLabel = if (type == CreateType.LIST && makeSmart) "Continue" else type.action

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            textStyle = MaterialTheme.typography.headlineSmall.copy(color = y.textPrimary),
            cursorBrush = SolidColor(y.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (valid) onCreate(type, text.text.trim(), makeSmart, wsId)
            }),
            // Only for a task. A list or a group is named literally — its title is whatever you
            // typed — so tinting part of it would promise a reading that is never applied.
            visualTransformation = if (type == CreateType.TASK) {
                rememberCaptureHighlight(allLabels, listNames, people, linkIds)
            } else {
                VisualTransformation.None
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).focusRequester(focus),
            decorationBox = { inner ->
                if (text.text.isEmpty()) Text(type.placeholder, style = MaterialTheme.typography.headlineSmall, color = y.textMuted.copy(alpha = 0.7f))
                inner()
            },
        )
        // Only while a `~` is being typed, and only for a task — a list is named literally, so
        // there is no destination to offer it.
        if (type == CreateType.TASK) {
            CaptureSuggestions(
                text = text.text,
                caret = text.selection.start,
                lists = listNames,
                people = people,
                tasks = taskMatches,
                modifier = Modifier.padding(top = 4.dp),
                onPick = { text = it },
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CreateType.entries.forEach { t ->
                SelectChip(
                    t.label,
                    selected = t == type,
                    mark = t.mark,
                    stretch = true,
                    onClick = { type = t },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // Only for the things that have no parent to inherit from. A task goes to the Inbox and a
        // block belongs to its page; a list or a group is the one create where the repo is a real
        // choice — and only worth asking when there is more than one answer.
        if (type != CreateType.TASK && workspaces.size > 1) {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(if (type == CreateType.GROUP) "Group lives in" else "List lives in", color = y.textMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    workspaces.forEach { w ->
                        SelectChip(w.name.ifBlank { "Untitled" }, selected = w.id == wsId) { wsId = w.id }
                    }
                }
            }
        }
        if (type == CreateType.LIST) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clickable { makeSmart = !makeSmart },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Make this a smart list", color = y.textPrimary, fontFamily = YantraText, fontWeight = FontWeight.W600, fontSize = YantraType.body)
                    Text("Auto-updates from conditions you set, instead of a fixed set of tasks", color = y.textMuted, fontSize = YantraType.caption)
                }
                Switch(checked = makeSmart, onCheckedChange = { makeSmart = it })
            }
        }
        Spacer(Modifier.height(16.dp))
        YantraButton(
            label = actionLabel,
            modifier = Modifier.fillMaxWidth(),
            enabled = valid,
            onClick = { onCreate(type, text.text.trim(), makeSmart, wsId) },
        )
    }
}


/** The two sides of Home. The week is the front; the lists are one step in. */
internal enum class HomeSide { WEEK, LISTS }

/**
 * Home's bar: two words, two marks, and the add key.
 *
 * **The words are the two sides of Home**, and they are words because there are only two and a
 * word needs no learning: the one you are on is set heavy, the other is quiet. They sit at the
 * left, where a thumb coming up from the corner finds them.
 *
 * The calendar and the focus ledger are the two other ways of *looking* at your work, and stay as
 * marks beside the one way of adding to it. The add key is the same object as the calendar's,
 * in the same corner on both — see [ie.shoonya.yantra.ui.components.AddKey].
 */
@Composable
private fun HomeDock(
    side: HomeSide,
    onSide: (HomeSide) -> Unit,
    onCreate: () -> Unit,
    onStats: () -> Unit,
    onCalendar: () -> Unit,
) {
    val y = Yantra.colors
    Row(
        // No ground and no navigation-bar inset of its own: it is a row inside the dock, which
        // carries both.
        Modifier.fillMaxWidth()
            // 22dp, the one page margin — CALENDAR_UI.md §1 asked for the bars to agree, and
            // PAGE_MARGIN is the number they should agree on rather than a third one.
            .padding(start = BAR_MARGIN, end = BAR_MARGIN, top = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WordTabs(
            options = HomeSide.entries.map { if (it == HomeSide.WEEK) "Week" else "Lists" },
            selected = HomeSide.entries.indexOf(side),
            onSelect = { onSide(HomeSide.entries[it]) },
            modifier = Modifier.weight(1f, fill = false).padding(end = 10.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            ie.shoonya.yantra.ui.components.BarKey(YantraMark.Calendar, "Calendar", onCalendar)
            Spacer(Modifier.width(8.dp))
            ie.shoonya.yantra.ui.components.BarKey(YantraMark.Stats, "Focus stats", onStats)
            Spacer(Modifier.width(10.dp))
            ie.shoonya.yantra.ui.components.AddKey(onClick = onCreate, contentDescription = "New")
        }
    }
}





@Composable
private fun MoveToGroupDialog(
    groups: List<NodeEntity>,
    currentGroupId: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
    onNewGroup: () -> Unit,
) {
    val y = Yantra.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to group") },
        text = {
            Column {
                MoveRow("Top level (no group)", selected = currentGroupId == null) { onPick(null) }
                groups.forEach { g ->
                    MoveRow(g.title.orEmpty().ifBlank { "Untitled group" }, selected = currentGroupId == g.id) { onPick(g.id) }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onNewGroup).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YantraIcon(YantraMark.Add, tint = y.accent, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("New group…", color = y.accentText, fontWeight = FontWeight.W700)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MoveRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val y = Yantra.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(18.dp).background(
                if (selected) y.accent else Color.Transparent,
                RoundedCornerShape(YantraRadius.tiny),
            ).border(2.dp, if (selected) y.accent else y.checkOutline, RoundedCornerShape(YantraRadius.tiny)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) YantraIcon(YantraMark.Check, tint = y.onAccent)
        }
        Spacer(Modifier.width(12.dp))
        Text(label, color = y.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}



/**
 * The way into search, drawn as the field it opens into: the raised fill, the mark, a few words.
 * Pressing it goes to the search screen, where the real field takes the keyboard.
 */
@Composable
private fun SearchEntry(onClick: () -> Unit) {
    val y = Yantra.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp)
            .clip(RoundedCornerShape(YantraRadius.pill))
            .background(y.tileWarm)
            .clickable(onClickLabel = "Search", onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YantraIcon(YantraMark.Search, size = 18.dp, tint = y.textDim, contentDescription = null)
        Spacer(Modifier.width(10.dp))
        Text("Search tasks and notes", fontSize = YantraType.body, color = y.textDim, maxLines = 1)
    }
}
