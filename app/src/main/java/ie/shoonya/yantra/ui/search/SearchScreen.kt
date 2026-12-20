package ie.shoonya.yantra.ui.search

import ie.shoonya.yantra.ui.components.sharedTitle
import ie.shoonya.yantra.ui.components.titleKey
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import ie.shoonya.yantra.ui.components.ARRIVE_MS
import ie.shoonya.yantra.ui.components.LEAVE_MS
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.components.rememberSettled
import ie.shoonya.yantra.ui.components.swapThrough

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import ie.shoonya.yantra.data.search.SearchKind
import ie.shoonya.yantra.data.search.SearchState
import ie.shoonya.yantra.ui.Routes
import ie.shoonya.yantra.ui.components.ComposedEmpty
import ie.shoonya.yantra.ui.components.NavCircle
import ie.shoonya.yantra.ui.components.PAGE_MARGIN
import ie.shoonya.yantra.ui.components.PageHeader
import ie.shoonya.yantra.ui.components.SectionLabel
import ie.shoonya.yantra.ui.components.YantraField
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.container
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraType

/**
 * Find a task, a list or a note by what it says.
 *
 * ## The field is at the bottom
 *
 * `DESIGN.md` gives the top third of a phone to the screen's name and nothing you have to hit, and
 * the bottom to every control that matters. A search field is the control on this screen, so it
 * sits where capture sits on a list: on the bottom edge, riding on the keyboard, with the clear
 * key beside it. The results read downward from under the name, the way every list here does.
 *
 * ## The page law, here
 *
 * One ground. The field is the raised fill and has no outline; a result is its words and the space
 * round them, with nothing drawn between two of them. A match is said by **weight** — the matched
 * letters are set at 700 against 500 — and never by the accent, which this app spends on your own
 * effort and on nothing else: a page of results each with a coloured word would be a page with the
 * accent on every row.
 *
 * With nothing typed the page holds what you last searched for, or nothing at all.
 */
private enum class SearchPhase { Recent, Waiting, Nothing, Results }

/** The phase, with the results it was showing — kept by the outgoing phase while it fades. */
private data class SearchView(val phase: SearchPhase, val found: SearchFound?)

@Composable
fun SearchScreen(nav: NavHostController) {
    val vm: SearchViewModel = viewModel { SearchViewModel(container()) }
    val rowMeta by vm.rowMeta.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val y = Yantra.colors
    val text = vm.text
    val typing = text.isNotBlank()

    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!vm.arrived) {
            vm.arrived = true
            runCatching { focus.requestFocus() }
        }
    }
    // Re-read on every return, as the Archive screen does: a task restored over there is no longer
    // archived, and nothing else would tell this screen so.
    LifecycleResumeEffect(Unit) {
        vm.shown()
        onPauseOrDispose { }
    }

    fun open(row: SearchRow) {
        vm.opened()
        val hit = row.hit
        nav.navigate(
            when {
                // An archived task has no page in the index to open. The archive is where it is,
                // and where it can be put back.
                hit.state == SearchState.ARCHIVED -> Routes.ARCHIVE
                hit.kind == SearchKind.SMART_LIST -> Routes.smart(hit.id)
                else -> Routes.node(hit.id)
            }
        )
    }

    Column(Modifier.fillMaxSize().background(y.page).statusBarsPadding()) {
        // The large word is for arriving. Once there is something typed it folds into the bar and
        // gives its height to the results, which with the keyboard up have little enough. Typing,
        // never scrolling: the results are only ever scrolled with the title already folded, and
        // nothing above a list may change height while the list is under a finger.
        PageHeader("Search", onBack = { nav.popBackStack() }, collapsed = typing)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val shown = found
            // Four states, and moving between them is a fade-through: what was there goes, what is
            // there now comes up a few dp. Keyed by state alone, so typing within the results does
            // not fade the page on each letter — the rows themselves move as the list narrows.
            val phase = when {
                !typing -> SearchPhase.Recent
                // Typed, and the first search has not come back: nothing, rather than a spinner
                // that would be gone before it was read.
                shown == null -> SearchPhase.Waiting
                shown.rows.isEmpty() -> SearchPhase.Nothing
                else -> SearchPhase.Results
            }
            AnimatedContent(
                targetState = SearchView(phase, shown),
                contentKey = { it.phase },
                transitionSpec = { swapThrough(rise = 16, sizeAnimated = false) },
                modifier = Modifier.fillMaxSize(),
                label = "searchPhase",
            ) { view ->
                val now = view.found
                when (view.phase) {
                SearchPhase.Recent -> Recent(recent, onPick = vm::onQuery, onClear = vm::clearRecent)
                SearchPhase.Waiting -> Box(Modifier.fillMaxSize())
                SearchPhase.Nothing -> ComposedEmpty("Nothing matches “${now?.query.orEmpty().take(40)}”")
                SearchPhase.Results -> if (now != null) {
                    val list = rememberLazyListState()
                    // Each new query reads from its top rather than wherever the last one had been
                    // scrolled to. One list across queries (it used to be a new one per letter), so
                    // a row that still matches stays and slides, and one that no longer does goes.
                    LaunchedEffect(now.query) { list.scrollToItem(0) }
                    // Dragging the results puts the keyboard away: you have stopped typing and
                    // started reading, and it is covering half of what there is to read.
                    LaunchedEffect(list) {
                        list.interactionSource.interactions.collect {
                            if (it is DragInteraction.Start) keyboard?.hide()
                        }
                    }
                    LazyColumn(
                        Modifier.fillMaxSize().testTag("searchResults"),
                        state = list,
                    ) {
                        var state: SearchState? = null
                        now.rows.forEach { row ->
                            if (row.hit.state != state) {
                                state = row.hit.state
                                // Open results need no heading: they are what was asked for.
                                // Finished ones say that they are, since it is why they are last.
                                val label = when (row.hit.state) {
                                    SearchState.OPEN -> null
                                    SearchState.DONE -> "Done"
                                    SearchState.ARCHIVED -> "Archived"
                                }
                                if (label != null) item(key = "label-$label") {
                                    SectionLabel(
                                        label,
                                        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                            .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 24.dp, bottom = 4.dp),
                                    )
                                }
                            }
                            item(key = "${row.hit.state}-${row.hit.id}") {
                                ResultRow(row, rowMeta[row.hit.id], arrives()) { open(row) }
                            }
                        }
                        if (now.total > now.rows.size) item(key = "more") {
                            Text(
                                "The first ${now.rows.size} of ${now.total}. Another word will narrow it.",
                                fontSize = YantraType.meta,
                                color = y.textDim,
                                modifier = Modifier.padding(horizontal = PAGE_MARGIN, vertical = 16.dp),
                            )
                        }
                        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
                    }
                }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            YantraField(
                value = text,
                onValue = vm::onQuery,
                placeholder = "Tasks, lists and notes",
                // The requester sits on the field's box and finds the text field inside it.
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("searchField"),
            )
            // Only while there is something to clear — a key that does nothing is not drawn. It
            // comes and goes sideways, the field giving it room, rather than in one frame.
            AnimatedVisibility(
                visible = text.isNotEmpty(),
                enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(tween(ARRIVE_MS, delayMillis = 40)),
                exit = fadeOut(tween(LEAVE_MS)) + shrinkHorizontally(shrinkTowards = Alignment.Start),
            ) {
                Row {
                    Spacer(Modifier.width(8.dp))
                    NavCircle(
                        mark = YantraMark.Close,
                        contentDescription = "Clear",
                        onClick = { vm.onQuery("") },
                    )
                }
            }
        }
    }
}

/**
 * One result: what it is called, the line it was found on if it was not found by its name, and
 * where it lives.
 *
 * Three lines at most and never an empty one — a title match has no snippet, and a list in the only
 * workspace has nothing to say about where. Finished results are set in the quiet ink; the heading
 * above them says why.
 */
@Composable
private fun ResultRow(
    row: SearchRow,
    /** A task hit's row facts: its line is a smart list's, the list included. */
    meta: ie.shoonya.yantra.ui.components.RowMetaEntry?,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val y = Yantra.colors
    val hit = row.hit
    val open = hit.state == SearchState.OPEN
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onOpen)
            .padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        val title = if (hit.title.isBlank()) AnnotatedString(untitled(hit.kind)) else marked(hit.title, hit.titleMarks, null)
        if (hit.kind == SearchKind.TASK) {
            // A task hit is the one task row's words: struck with the pen when it is finished, as
            // it is on its list — not merely greyed. No glyph: a result opens, it does not tick.
            ie.shoonya.yantra.ui.components.TaskRowBody(
                taskId = hit.id,
                title = title,
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(
                    color = if (hit.title.isBlank() || !open) y.textDim else y.textPrimary,
                ),
                done = !open,
                meta = androidx.compose.runtime.remember(meta, open) {
                    meta?.let {
                        ie.shoonya.yantra.ui.format.rowMetaParts(
                            it.task.copy(done = !open),
                            ie.shoonya.yantra.ui.format.RowMetaContext(
                                today = java.time.LocalDate.now(),
                                now = java.time.LocalTime.now(),
                                me = it.me,
                            ),
                        )
                    }.orEmpty()
                },
            )
        } else Text(
            title,
            fontSize = YantraType.row,
            lineHeight = 20.sp,
            fontWeight = FontWeight.W500,
            color = when {
                hit.title.isBlank() -> y.textMuted
                open -> y.textPrimary
                else -> y.textMuted
            },
            // Two, so a match late in a long title is still on screen.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            // A result is a way into its page like any row is: the name goes with it.
            modifier = Modifier.sharedTitle(
                titleKey(hit.id),
                enabled = hit.kind != SearchKind.EVENT,
                text = hit.title.takeIf { hit.kind != SearchKind.EVENT },
            ),
        )
        hit.snippet?.let { snippet ->
            Text(
                marked(snippet.text, snippet.marks, if (open) y.textPrimary else y.textSecondary),
                fontSize = YantraType.meta,
                color = y.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        // A task with a line already says where it lives, in it.
        if (row.where.isNotEmpty() && !(hit.kind == SearchKind.TASK && meta != null)) {
            // Where it lives, said the one way (WhereMark). Search knows the name, not the hue.
            ie.shoonya.yantra.ui.components.WhereMark(row.where, workspace = null, dim = true, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

private fun untitled(kind: SearchKind): String = when (kind) {
    SearchKind.LIST, SearchKind.SMART_LIST -> "Untitled list"
    SearchKind.TASK -> "Untitled task"
    SearchKind.EVENT -> "Untitled event"
}

/**
 * [text] with its matched parts set heavier — the one way a match is shown, on a title and on a
 * snippet alike. [ink] lifts the match out of a quiet line as well; a title is already in full ink
 * and passes null.
 */
private fun marked(text: String, marks: List<IntRange>, ink: Color?): AnnotatedString =
    buildAnnotatedString {
        append(text)
        val style = if (ink == null) SpanStyle(fontWeight = FontWeight.W700)
        else SpanStyle(fontWeight = FontWeight.W700, color = ink)
        marks.forEach { r ->
            val from = r.first.coerceIn(0, text.length)
            val to = (r.last + 1).coerceIn(from, text.length)
            if (to > from) addStyle(style, from, to)
        }
    }

/** What was searched for before, to search for again. Nothing at all when there is nothing. */
@Composable
private fun Recent(recent: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    val y = Yantra.colors
    // Kept even when empty, so "Clear" lets the rows go rather than cutting the list in one frame.
    // What was there on arrival is simply there.
    val settled = rememberSettled(recent.isNotEmpty())
    LazyColumn(Modifier.fillMaxSize()) {
        if (recent.isNotEmpty()) item(key = "label") {
            Row(
                arrives(fadeIn = settled).fillMaxWidth().padding(start = PAGE_MARGIN),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Recent", Modifier.weight(1f))
                Text(
                    "Clear",
                    fontSize = YantraType.meta,
                    fontWeight = FontWeight.W600,
                    color = y.textMuted,
                    modifier = Modifier
                        .clickable(onClick = onClear)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = PAGE_MARGIN, vertical = 15.dp),
                )
            }
        }
        items(recent, key = { it }) { query ->
            Row(
                arrives(fadeIn = settled)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onPick(query) }
                    .padding(horizontal = PAGE_MARGIN),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    query,
                    fontSize = YantraType.row,
                    color = y.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
