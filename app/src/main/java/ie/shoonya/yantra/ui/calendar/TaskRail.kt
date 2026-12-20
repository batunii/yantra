package ie.shoonya.yantra.ui.calendar

import ie.shoonya.yantra.ui.components.partsUnder
import ie.shoonya.yantra.ui.components.IconKey
import ie.shoonya.yantra.ui.theme.YantraSpace
import ie.shoonya.yantra.ui.components.sharedTitle
import ie.shoonya.yantra.ui.components.titleKey
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.SelectChip
import ie.shoonya.yantra.ui.components.Note
import ie.shoonya.yantra.ui.components.arrives
import ie.shoonya.yantra.ui.components.ChipSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.data.db.RailTask
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraMono
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/**
 * The tasks beside the day — CALENDAR_PLAN.md §13.
 *
 * A calendar can only draw what has a date, so the task most in need of a time is the one it cannot
 * show. This is that list, cut four ways.
 *
 * **Two ways to place one, and the slow one is the one the rail explains.** Tapping a task lifts it;
 * the next tap on an hour puts it there. That is the path that cannot be dropped between two
 * scrolling surfaces, so it is what the hint describes and what a test drives.
 *
 * **Long press and drag** is the accelerator on top: hold a row and pull it onto the day, and the
 * hour under your finger draws itself as you go. It is the better gesture when it works and the one
 * that can fail on a real finger, which is why it arrived second rather than instead.
 */
@Composable
fun TaskRail(
    shelves: Map<RailBucket, List<RailTask>>,
    shelf: RailBucket,
    armed: String?,
    onShelf: (RailBucket) -> Unit,
    onArm: (RailTask?) -> Unit,
    onOpen: (String) -> Unit,
    /**
     * Whether a row's name travels to the task's page when opened. Off where the rail sits in a
     * sheet that opens nothing — a sheet is its own window, and a name can't fly out of it.
     */
    shareTitles: Boolean = true,
    /** The day being planned: a task due on it is that day's to say, as under a Week heading. */
    day: java.time.LocalDate? = null,
    /** A row has been held and is now being pulled onto the day. */
    onDragStart: (RailTask) -> Unit = {},
    /** Where the finger is, in root coordinates — the only space both surfaces share. */
    onDragTo: (Offset) -> Unit = {},
    /** Let go. Whether that lands anywhere is the day's business, not the rail's. */
    onDrop: () -> Unit = {},
    modifier: Modifier = Modifier,
    /**
     * False until the tasks have been read once. Until then the tray is drawn bare: shelves with no
     * counts and "Nothing due today" were what showed for the first frames of every open, and an
     * empty state that is not true is worse than nothing.
     */
    loaded: Boolean = true,
) {
    val y = Yantra.colors
    // Rows already there when the rail first draws are simply there; only later changes move.
    val settled = ie.shoonya.yantra.ui.components.rememberSettled(loaded)

    // The first chip is the day on screen. When that is another day it holds the day's own tasks
    // and, under them, today's still waiting for a time — paging to tomorrow is often how today's
    // leftovers get moved there, so they stay in reach without a click. The chips themselves never
    // move or multiply (see railShelves): DAY is never a chip of its own, it is part of the first.
    val shelf = if (shelf == RailBucket.DAY) RailBucket.TODAY else shelf
    val planningOther = RailBucket.DAY in shelves
    // One row of the tray; [under] is the day its line is read against (a date equal to it is left out).
    val railRow: @Composable androidx.compose.foundation.lazy.LazyItemScope.(RailTask, java.time.LocalDate?) -> Unit = { task, under ->
        val entry = ie.shoonya.yantra.ui.components.LocalRowMeta.current[task.nodeId]
        val meta = androidx.compose.runtime.remember(entry, under) { entry?.partsUnder(under).orEmpty() }
        RailRow(
            meta = meta,
            modifier = arrives(fadeIn = settled),
            task = task,
            armed = task.nodeId == armed,
            shareTitle = shareTitles,
            onTap = { onArm(if (task.nodeId == armed) null else task) },
            onOpen = { onOpen(task.nodeId) },
            onDragStart = { onDragStart(task) },
            onDragTo = onDragTo,
            onDrop = onDrop,
        )
    }
    Column(modifier.testTag("rail")) {
        if (!loaded) return@Column
        // The four shelves, always all four — see railShelves. Scrollable because four words do not
        // fit a quarter of a phone, and wrapping them would move the day.
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // The app's own chip, at the size the app's chips are. These were a row of 10sp words
            // about 22dp tall — a thing to squint at and then miss with a thumb.
            RailBucket.entries.filter { it != RailBucket.DAY }.forEach { b ->
                val first = b == RailBucket.TODAY
                val count = shelves[b].orEmpty().size + if (first) shelves[RailBucket.DAY].orEmpty().size else 0
                val name = if (first && planningOther) shelfName(RailBucket.DAY, day) else b.label
                SelectChip(
                    label = if (count > 0) "$name  $count" else name,
                    selected = b == shelf,
                    size = ChipSize.Small,
                    onClick = { onShelf(b) },
                )
            }
        }

        // The instruction only exists while it is true. A standing hint is furniture. It opens and
        // closes rather than shoving the list down a line in one frame.
        androidx.compose.animation.AnimatedVisibility(
            visible = armed != null,
            enter = ie.shoonya.yantra.ui.components.revealIn,
            exit = ie.shoonya.yantra.ui.components.revealOut,
        ) {
            Text(
                "Tap a time on the day",
                fontSize = YantraType.meta,
                fontWeight = FontWeight.W600,
                color = y.accentText,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
            )
        }

        // A different shelf is a different list: the old one goes, the new one comes up. Within a
        // shelf, rows come and go one at a time (a task placed on the day leaves its shelf).
        androidx.compose.animation.AnimatedContent(
            targetState = shelf,
            transitionSpec = { ie.shoonya.yantra.ui.components.swapThrough(rise = 12, sizeAnimated = false) },
            modifier = Modifier.fillMaxSize(),
            label = "railShelf",
        ) { shown ->
        // On another day, the first chip is two runs: that day's, then today's still waiting.
        val ownDay = if (shown == RailBucket.TODAY && planningOther) shelves[RailBucket.DAY].orEmpty() else null
        val tasks = shelves[shown].orEmpty()
        if (tasks.isEmpty() && ownDay.isNullOrEmpty()) {
            Note(emptyWord(if (ownDay != null) RailBucket.DAY else shown, day), Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
        } else {
            // A fresh list per day: the list keeps its place by task, so paging to tomorrow stayed
            // pinned to today's first row and tomorrow's own (and "Still today") sat above, unseen.
            val listState = androidx.compose.runtime.remember(day) { androidx.compose.foundation.lazy.LazyListState() }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                if (ownDay != null) {
                    if (ownDay.isEmpty()) {
                        item(key = "own-empty") {
                            Note(emptyWord(RailBucket.DAY, day), Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp))
                        }
                    }
                    items(ownDay, key = { it.nodeId }) { task -> railRow(task, day) }
                    if (tasks.isNotEmpty()) {
                        item(key = "still-today") {
                            Text(
                                "Still today",
                                fontSize = YantraType.meta,
                                fontWeight = FontWeight.W600,
                                color = y.textDim,
                                modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
                // Today's rows are today's, whatever day is on screen: the chip or the heading says
                // "Today", so the rows don't repeat it as a chip each.
                items(tasks, key = { it.nodeId }) { task ->
                    railRow(task, if (shown == RailBucket.TODAY) java.time.LocalDate.now() else day)
                }
            }
        }
        }
    }
}

/** What an empty shelf says. Each one means something different, so none of them says "No items". */
private fun emptyWord(shelf: RailBucket, day: java.time.LocalDate?): String = when (shelf) {
    RailBucket.TODAY -> "Nothing due today."
    RailBucket.DAY ->
        "Nothing due ${shelfName(shelf, day).lowercase().takeIf { it == "tomorrow" || it == "yesterday" } ?: "that day"}."
    RailBucket.SOON -> "No deadlines coming up."
    RailBucket.UNDATED -> "Everything has a date."
    RailBucket.OTHER -> "Nothing else waiting."
}

/**
 * One task, waiting for a time.
 *
 * Three things you might want from a row, and each has its own gesture: **tap** lifts it, **hold and
 * pull** puts it straight on the day, and the **chevron** opens the task.
 *
 * **The chevron appears only when there is room for it to be a second target.** It was taken away
 * once for being a trap: in a rail a quarter of a phone *wide*, a 28dp button sits with its left
 * edge one point from the centre of the row, so a tap aimed at the middle opens the task instead of
 * lifting it — which is the rail's whole purpose failing on its commonest gesture. Rather than trust
 * that no layout will ever be that narrow, the row measures itself and simply does without below
 * [ROOM_FOR_OPEN]. A row with one target degrades to arming, which is the thing you came for; the
 * task is still reachable from the block once it is on the day.
 *
 * Long press is the drag now rather than the open, because pulling a task onto an hour is the thing
 * a held row wants to do.
 */
@Composable
private fun RailRow(
    modifier: Modifier = Modifier,
    task: RailTask,
    armed: Boolean,
    shareTitle: Boolean = true,
    /** The task's row line — the one every task row has (`rowMetaParts`). */
    meta: List<ie.shoonya.yantra.ui.format.MetaPart> = emptyList(),
    onTap: () -> Unit,
    onOpen: () -> Unit,
    onDragStart: () -> Unit = {},
    onDragTo: (Offset) -> Unit = {},
    onDrop: () -> Unit = {},
) {
    val y = Yantra.colors
    // Its own position, so a drag can be reported in a space the day also understands. The row is
    // inside a scrolling list inside a pane; nothing else in the chain knows where it ended up.
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val roomForOpen = maxWidth >= ROOM_FOR_OPEN
    Row(
        Modifier
            .fillMaxWidth()
            // A line on the tray. Picked up, it wears the accent's wash — state, the one fill a row
            // has — and no outline; put down, it is words.
            .clip(RoundedCornerShape(YantraRadius.block))
            .then(if (armed) Modifier.background(y.accentFill) else Modifier)
            .clickable(onClick = onTap)
            .onGloballyPositioned { coords = it }
            .pointerInput(task.nodeId) {
                // After a long press, because a plain drag inside a scrolling list is a scroll —
                // the same reason the blocks on the timeline wait for one. The lift is what says
                // the row is yours to move.
                detectDragGesturesAfterLongPress(
                    onDragStart = { onDragStart() },
                    onDrag = { change, _ ->
                        change.consume()
                        // Root coordinates: the rail and the day are siblings with no shared
                        // ancestor either of them can see, and root is the space they do share.
                        coords?.takeIf { it.isAttached }?.let { onDragTo(it.localToRoot(change.position)) }
                    },
                    onDragEnd = { onDrop() },
                    onDragCancel = { onDrop() },
                )
            }
            .heightIn(min = 48.dp)
            .padding(start = YantraSpace.m, end = 0.dp, top = 6.dp, bottom = 6.dp)
            .testTag("rail:${task.nodeId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The one task row's words, with no glyph: the rail arms a task rather than ticking it.
        ie.shoonya.yantra.ui.components.TaskRowBody(
            taskId = task.nodeId,
            // Collapsed, like everywhere else a title is shown away from the page it is typed
            // on — see CalendarBucketer.shown. A rail chip is two lines of a phone's width, and
            // `[[Call Bob|^9f1e…]]` spends both of them on punctuation.
            title = androidx.compose.ui.text.AnnotatedString(Links.plain(task.title.orEmpty()).ifEmpty { "Untitled" }),
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(
                color = if (armed) y.accentText else y.textPrimary,
            ),
            done = false,
            travels = shareTitle,
            meta = meta,
            modifier = Modifier.weight(1f),
            below = if (task.sittings > 1) ({
                // Only shown once there is more than one, because "1" beside every planned task is
                // a column of ones telling you nothing.
                Text(
                    "planned ${task.sittings}×",
                    fontSize = YantraType.caption,
                    color = if (armed) y.accentText.copy(alpha = 0.75f) else y.textDim,
                )
            }) else null,
        )
        // The task itself, for when what you want is to read it rather than to schedule it.
        if (roomForOpen) {
            IconKey(
                YantraMark.Forward, "Open", onClick = onOpen,
                modifier = Modifier.testTag("open:${task.nodeId}"),
                tint = if (armed) y.accentText else y.textDim,
                onClickLabel = "Open the task",
            )
        }
    }
    }
}

/**
 * How wide a row has to be before it can hold two targets.
 *
 * A 28dp button and a title worth reading beside it. Below this the row carries one gesture, and the
 * one it keeps is the one the rail exists for.
 */
private val ROOM_FOR_OPEN = 120.dp

/**
 * A shelf's name. The day's own shelf is named for the day being planned — "Tomorrow", "Wed 23" —
 * beside Today, which keeps its name: planning tomorrow is often moving today's things onto it.
 */
internal fun shelfName(shelf: RailBucket, day: java.time.LocalDate?): String {
    if (shelf != RailBucket.DAY || day == null) return shelf.label
    val today = java.time.LocalDate.now()
    return ie.shoonya.yantra.ui.format.Dates.relativeDay(day, today)
        ?: "${day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} ${day.dayOfMonth}"
}
