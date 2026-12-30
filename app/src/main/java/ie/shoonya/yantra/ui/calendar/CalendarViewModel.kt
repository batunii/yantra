package ie.shoonya.yantra.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.Trace
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.RailTask
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * A month of the calendar — CALENDAR_PLAN.md §6.
 *
 * The window queried is the **grid**, not the month: the six-week grid shows the last days of the
 * previous month and the first of the next, and a dot missing from those cells would make the grid
 * look emptier than the document is.
 */
class CalendarViewModel(private val container: AppContainer) : ViewModel() {

    /** The last overlay line said, so the same sentence is not repeated every frame. */
    private var lastOverlay: String? = null


    private val zone: ZoneId = ZoneId.systemDefault()

    private val device = ie.shoonya.yantra.data.device.DeviceCalendarSource(container.app)
    private val calendarChoice = ie.shoonya.yantra.data.device.CalendarChoice(container.app)

    /**
     * Asked again whenever the overlay might have changed — a permission granted, a calendar ticked.
     *
     * A screen cannot observe a `SharedPreferences` write or a permission grant through a Flow, and
     * both happen while this view model is alive. One nudge covers them.
     */
    private val overlay = MutableStateFlow(0)

    fun overlayChanged() { overlay.value++ }

    private val _month = MutableStateFlow(YearMonth.now())
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    /**
     * How many days the multi-day view shows — seven on a tablet, three on a phone.
     *
     * Set by the screen, which is the only thing that knows how wide it is. A seven-column week on a
     * phone gives each day about fifty pixels, which fits a coloured sliver and no words.
     */
    var daysOnScreen: Int = 7
        private set

    fun setDaysOnScreen(count: Int) { daysOnScreen = count }

    /**
     * Month, week or day — the same data, three amounts of detail.
     *
     * Opens on the **day**, because that is the one you can work in: it draws to scale, it takes a
     * task from the rail, and it is where a sitting gets made. A month answers "when is that thing"
     * and is one tap away for it; landing there meant the calendar opened on the only view that
     * cannot be planned in.
     */
    private val _mode = MutableStateFlow(CalendarMode.DAY)
    val mode: StateFlow<CalendarMode> = _mode.asStateFlow()

    fun setMode(m: CalendarMode) { _mode.value = m }

    private val _selected = MutableStateFlow(LocalDate.now())
    val selected: StateFlow<LocalDate> = _selected.asStateFlow()

    /**
     * Pages the month grid without touching the chosen day: the list under the grid stays what it
     * was, because what is on a day does not change by looking at another month.
     */
    fun page(month: YearMonth) {
        _month.value = month
    }

    fun show(month: YearMonth) {
        _month.value = month
        // Keep the selection inside what is on screen, or the day list below the grid describes a
        // day nobody can see. Same day-of-month where the month has one; its last day otherwise,
        // which is what stops the 31st vanishing on the way into November.
        val day = _selected.value
        if (YearMonth.from(day) != month) {
            _selected.value = month.atDay(minOf(day.dayOfMonth, month.lengthOfMonth()))
        }
    }

    fun select(day: LocalDate) {
        _selected.value = day
        if (YearMonth.from(day) != _month.value) _month.value = YearMonth.from(day)
    }

    fun today() {
        _month.value = YearMonth.now()
        _selected.value = LocalDate.now()
    }

    /**
     * Steps by whatever the current view is a view *of* — a month, a week, or a day.
     *
     * The arrows mean "next one of these", not "next month" regardless of what is on screen, which
     * is what makes them usable in the week view rather than a way to lose your place.
     */
    fun step(forward: Int) {
        when (_mode.value) {
            CalendarMode.MONTH -> show(_month.value.plusMonths(forward.toLong()))
            // Steps by however many days are on screen, so the arrows move you exactly one
            // screenful whether that is a week or three days.
            CalendarMode.WEEK -> select(_selected.value.plusDays((forward * daysOnScreen).toLong()))
            CalendarMode.DAY -> select(_selected.value.plusDays(forward.toLong()))
        }
    }

    /**
     * What is on the days around the month, or null before it has been read once. Kept apart from
     * [days] so the screen can tell "nothing on this day" from "not read yet" — the first used to
     * be drawn during the second, for the frames of every open.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val daysRead: StateFlow<CalendarDays?> = combine(_month, _selected) { month, day ->
            // The months either side too, so a page coming in under the finger already has what
            // is on it — and the chosen day, which a month paged away from no longer contains.
            val from = minOf(monthGrid(month.minusMonths(1).atDay(1)).first(), day)
            val to = maxOf(monthGrid(month.plusMonths(1).atDay(1)).last(), day).plusDays(1)
            from to to
        }
        .distinctUntilChanged()
        .flatMapLatest { (from, to) -> window(from, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val days: StateFlow<CalendarDays> = daysRead.map { it.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * The days the week Home scrolls through — see [weekWindow].
     *
     * Fixed when this view model is made. The window is nineteen weeks wide and Home is rebuilt
     * with the process, so it does not chase midnight: a day that has just become today is still
     * inside it, and the screen asks the clock itself which heading to colour.
     */
    val weekDays: List<LocalDate> = weekWindow(LocalDate.now())

    /** Everything on [weekDays], bucketed by day — the same reading the month grid gets. */
    val week: StateFlow<CalendarDays> = window(weekDays.first(), weekDays.last().plusDays(1))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Everything on the days from [from] up to [toExclusive]: events, due tasks, and the phone's
     * own calendars, as one map.
     *
     * One function for every span the app draws. The month asked for its six-week grid and nothing
     * else did, so this lived inline there; Home now asks for a run of weeks, and two copies of
     * the reconcile-then-bucket below would be two places for a meeting to be drawn twice.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun window(from: LocalDate, toExclusive: LocalDate): kotlinx.coroutines.flow.Flow<CalendarDays> {
            val fromUtc = from.atStartOfDay(zone).toInstant().toEpochMilli()
            val toUtc = toExclusive.atStartOfDay(zone).toInstant().toEpochMilli()

            val events = container.db.eventDao().inRange(fromUtc, toUtc)
            val tasks = dueDefId()
                .flatMapLatest { defId ->
                    if (defId == null) flowOf(emptyList<ie.shoonya.yantra.data.db.DueRow>())
                    else container.db.propertyDao().observeDueInRange(defId, fromUtc, toUtc)
                }

            // The phone's own calendars, re-read when the provider changes and when the choice
            // does. Permission is checked at the point of asking rather than remembered: it can be
            // revoked from Settings while this screen is open, and the honest response to that is an
            // empty overlay on the next emission rather than stale rows.
            val theirs = combine(device.changes(), overlay) { _, _ -> Unit }
                .map {
                    device.instances(fromUtc, toUtc, calendarChoice.effective(device))
                }
                // A content-provider query and a preferences read: off the main thread, which is
                // where it ran, between frames of whatever the screen was animating.
                .flowOn(kotlinx.coroutines.Dispatchers.IO)

            // Task id → its list's colour, for the sittings on screen. The same query the now
            // player reads, so a task that is teal on the bar is teal as an hour on the day.
            val origins = container.taskOriginRows
                .map { rows ->
                    rows.mapNotNull { r ->
                        ie.shoonya.yantra.data.label.LabelPalette.byName(r.listColor)
                            ?.let { r.id to it.light }
                    }.toMap()
                }

            return combine(events, tasks, theirs, origins) { e, t, d, listTints ->
                // Before drawing, not after: a block drawn from a stale due date would be visibly
                // wrong for one frame and then jump.
                reconcile(e, t, d)
                // The line that answers "why are there two of this meeting" without anybody having
                // to describe it: how many of theirs are on screen, how many lines of ours claim
                // one, and how many actually met. Said here rather than inside the bucketer, which
                // is pure and tested on the JVM — a log call in there drags android.util.Log into
                // every one of those tests, and they fail rather than run.
                val mine = e.count { it.nodeExtUid != null } + t.count { it.extUid != null }
                if (d.isNotEmpty() || mine > 0) {
                    val unidentified = d.count { it.uid == null }
                    // Only when the answer changes. This sits in a `combine` that re-runs on every
                    // emission of four flows, so it was saying the same sentence hundreds of times
                    // a minute — 1287 identical lines against 14 useful ones in one two-minute
                    // recording, which is a log that buries the thing you opened it for. The line
                    // is worth keeping and worth saying once: what it answers is "why are there two
                    // of this meeting", and that is a question about a state, not about a frame.
                    val said = "theirs=${d.size} ours=$mine" +
                        if (unidentified > 0) " unidentified=$unidentified" else ""
                    if (said != lastOverlay) {
                        lastOverlay = said
                        Trace.log("overlay", said)
                    }
                }
                CalendarBucketer.bucket(
                    order = container.taskOrder.current,
                    // The repository as a hue, by the same rule the smart lists and the widget
                    // already follow — including the part where a single open repository gets none,
                    // because then it distinguishes nothing and would only tint the whole app.
                    workspaceTints = workspaceTints(),
                    listTints = listTints,
                    events = e,
                    // A sitting is drawn as its task, and tapping it should reach the task.
                    sittingOf = e.mapNotNull { row -> row.event.forNodeId?.let { row.event.nodeId to it } }.toMap(),
                    tasks = t,
                    // The title comes down with the row, joined from node — see [EventWithTitle].
                    titles = e.mapNotNull { row -> row.displayTitle?.let { row.event.nodeId to it } }.toMap(),
                    device = d,
                    from = from,
                    toExclusive = toExclusive,
                    zone = zone,
                )
            }
                // Bucketing three months of rows is not work for the thread drawing the swipe.
                .flowOn(kotlinx.coroutines.Dispatchers.Default)
    }

    /**
     * Keeps a task's due date in step with the meeting it is about — CALENDAR_PLAN.md §20, §22.
     *
     * **Everything in this app that acts on a time reads our own row.** Today, the rail, the widget
     * and the reminder scheduler all read the task's `due:`. For a task about somebody else's
     * meeting, that date is what the meeting said when the task was made — so moving the meeting in
     * the other calendar would leave the task due at the old hour, in Today on the wrong day, with
     * an alarm to match.
     *
     * One rule repairs all of it: when the meeting has moved, rewrite the line. Nothing else then
     * has to know a provider exists. It is a write to **our** file and never to theirs — there is no
     * permission to do the latter and there never will be.
     *
     * Self-terminating by construction: the rewrite makes the next comparison equal. Guarded on an
     * actual difference, because rewriting on every read would dirty the repository each time the
     * calendar is looked at and fill somebody's history with empty diffs.
     */
    private fun reconcile(
        ours: List<ie.shoonya.yantra.data.db.EventWithTitle>,
        tasks: List<ie.shoonya.yantra.data.db.DueRow>,
        theirs: List<ie.shoonya.yantra.data.device.DeviceEvent>,
    ) {
        if (theirs.isEmpty()) return
        val byKey = theirs.mapNotNull { d -> d.uid?.let { externalKey(it, occurrenceOf(d, zone)) to d } }.toMap()
        val byUid = theirs.mapNotNull { d -> d.uid?.let { it to d } }.toMap()
        fun match(uid: String?, occurrence: String?) =
            uid?.let { byKey[externalKey(it, occurrence)] ?: byUid[it] }

        // Event nodes: their own times are the cache, so they are what gets corrected.
        for (row in ours) {
            val d = match(row.nodeExtUid, row.nodeExtStart) ?: continue
            val (start, end) = deviceLocalSpan(d, zone)
            // The event's *own* words, deliberately: this is deciding whether the file still
            // describes the meeting the device calendar holds. A sitting never reaches here —
            // it has no external uid — and if one did, comparing the task's title to a
            // meeting's would rewrite the file on every pass.
            if (d.title == row.ownTitle &&
                row.event.startLocal == start.toString() &&
                row.event.endLocal == end.toString()
            ) continue
            viewModelScope.launch {
                container.workspaces.writerFor(row.event.nodeId).editEvent(row.event.nodeId, PLACED) { e ->
                    // The words follow too: a meeting that was renamed should not leave a file
                    // describing the old one.
                    e.copy(
                        title = d.title,
                        time = e.time.copy(start = start, end = end, allDay = d.allDay),
                        raw = null,
                    )
                }
            }
        }

        // And a task about a meeting, for anyone who turned one into work.
        for (t in tasks) {
            val d = match(t.extUid, t.extStart) ?: continue
            val (start, end) = deviceLocalSpan(d, zone)
            val startMillis = start.atZone(zone).toInstant().toEpochMilli()
            val minutes = java.time.Duration.between(start, end).toMinutes().toInt().takeIf { it > 0 }
            if (t.dueMillis == startMillis && t.durationMin == minutes) continue
            viewModelScope.launch {
                container.workspaces.writerFor(t.nodeId).editTask(t.nodeId, PLACED) { task ->
                    val due = task.due ?: return@editTask task
                    task.copy(
                        due = due.movedTo(start, zone)
                            .copy(duration = minutes?.let { java.time.Duration.ofMinutes(it.toLong()) }),
                        raw = null,
                    )
                }
            }
        }
    }

    /**
     * Opens somebody else's meeting as a node of yours, making one the first time — §23.
     *
     * **An event node, not a task.** The app has had the shape all along: `NodeType.EVENT` is a
     * `node` row with an `event` row of event-specific columns beside it — a node with everything a
     * node has, and a start, an end, a place and a colour as well. That is the thing to open.
     *
     * Made **lazily**, on the first tap, so a calendar of two hundred meetings costs two hundred
     * nothing until you touch one. Made **once**: the second tap finds the line already there by the
     * identity its sync source gave the meeting, and goes to the same page.
     *
     * One node, and the day still draws one block — the meeting's, at the meeting's hours, which
     * takes you here. Nothing is duplicated because nothing is copied: the title and times on the
     * line are what lets it be found and drawn when the calendar cannot be read, and everything else
     * is read live from the calendar that owns it.
     */
    fun openLocally(item: DayItem.Device, onOpen: (String) -> Unit) {
        val existing = item.noteId
        if (existing != null) {
            Trace.log("calendar", "tap on their meeting uid=${Trace.uid(item.uid)} -> existing node ${Trace.id(existing)}")
            onOpen(existing)
            return
        }
        // An event the provider gives no identity for still has to open. `UID_2445` is null on some
        // providers and `_SYNC_ID` is null on a calendar with no account behind it, and a tap that
        // silently did nothing was the worst of the available answers — it read as the app being
        // broken half the time, because it was broken for half the calendars.
        //
        // The fallback is this device's own row id, marked as such. It cannot mean anything on
        // another phone, and saying so in the file is better than pretending otherwise: a meeting
        // that only exists on this device was never going to be recognised on another one.
        val uid = item.uid ?: "local:${item.eventId}"
        viewModelScope.launch {
            val page = container.nodes.inboxList()
            val id = container.workspaces.writerFor(page).addEvent(
                pageId = page,
                event = ie.shoonya.yantra.data.format.EventRef(
                    id = "",
                    title = item.title,
                    time = ie.shoonya.yantra.data.format.EventTime(
                        start = item.start,
                        end = item.end,
                        zone = null,
                        allDay = item.allDay,
                    ),
                    location = item.location,
                    // The calendar itself, as the account names it — `shrey@napkin.ie`. Not the
                    // GitHub login this device signs in with: those are two different identities,
                    // and the question a row has to answer is *which calendar*, not *which
                    // account pushed the file*. One person may keep a work calendar and a personal
                    // one, and telling those apart is worth as much as telling two people apart.
                    author = item.account,
                    external = ie.shoonya.yantra.data.format.ExternalRef(
                        uid = uid,
                        // Named only when the meeting repeats, so a page about this Monday does not
                        // become the page for every Monday.
                        occurrence = if (item.repeating) item.start else null,
                    ),
                ),
            )
            if (id.isEmpty()) {
                // The one outcome a tap must never have: nothing, with no reason given.
                Trace.warn("calendar", "tap on their meeting uid=${Trace.uid(uid)} made no node")
                return@launch
            }
            Trace.log("calendar", "tap on their meeting uid=${Trace.uid(uid)} -> made node ${Trace.id(id)}")
            onOpen(id)
        }
    }

    /**
     * Turns an event into a task — CALENDAR_PLAN.md §21.
     *
     * The one way to write about anything on your calendar. A task is this app's only noun that
     * carries a document, and it already has the checkbox, the list, the focus timer and the place
     * in Today that a second page-bearing thing would have had to grow for itself.
     *
     * Lossless, because a due date has carried a **duration** since §10 — which is what lets a task
     * be drawn to scale on a timeline at all. An hour-long event is an hour-long task.
     *
     * **The id is kept.** `editBlock` maps a block to a block and the node is the same node, so an
     * event that already had notes written on it comes out as a task with those notes: this upgrades
     * what is there rather than replacing it.
     *
     * The one thing a task line cannot hold is a colour, and that is a real loss rather than a
     * rounding — see §21.
     */
    fun turnIntoTask(nodeId: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val writer = container.workspaces.writerFor(nodeId)
            var location: String? = null
            writer.editBlock(nodeId, PLACED) { b ->
                if (b !is ie.shoonya.yantra.data.format.EventRef) b else {
                    location = b.location
                    ie.shoonya.yantra.data.format.TaskRef(
                        id = b.id,
                        title = b.title.ifBlank { "Untitled" },
                        due = ie.shoonya.yantra.data.format.DueSpec(
                            value = if (b.time.allDay) {
                                ie.shoonya.yantra.data.format.DueValue.AllDay(b.time.start.toLocalDate())
                            } else {
                                ie.shoonya.yantra.data.format.DueValue.At(b.time.start.atZone(zone).toInstant())
                            },
                            reminders = listOfNotNull(b.reminderMin),
                            // An all-day task is a day, not a span: giving it twenty-four hours
                            // would draw a block down the whole ruler for something that has no
                            // hours of its own.
                            duration = if (b.time.allDay) null else b.time.duration.takeIf { !it.isZero },
                        ),
                        labels = b.labels,
                        priority = b.priority,
                        indent = b.indent,
                        raw = null,
                    )
                }
            }
            // A task has nowhere to put a place, and a page is exactly where a detail about a thing
            // belongs. Written only when there is one, so an ordinary event does not earn a file it
            // has no use for.
            location?.takeIf { it.isNotBlank() }?.let { where ->
                writer.addBlock(nodeId, ie.shoonya.yantra.data.db.NodeType.PARAGRAPH, where)
            }
            onDone(nodeId)
        }
    }


    /** The day list under the grid. */

    /**
     * Which hue each open repository wears, or nothing at all when only one is open.
     *
     * Asked of the container rather than recomputed here, because a workspace's colour is now
     * *stored* and correctable — recomputing it from the name would quietly ignore the one the user
     * picked in Settings, and this screen would be the only place it disagreed.
     */
    private fun workspaceTints(): Map<String, Long> =
        container.workspaceColours().mapNotNull { (id, name) ->
            ie.shoonya.yantra.data.label.LabelPalette.byName(name)?.let { id to it.light }
        }.toMap()

    private fun dueDefId() = container.db.propertyDao().observeBuiltInDefIdByName(BuiltIns.DUE_NAME)

    private fun deadlineDefId() =
        container.db.propertyDao().observeBuiltInDefIdByName(BuiltIns.DEADLINE_NAME)

    // ---- the rail: tasks waiting for a time — CALENDAR_PLAN.md §13 ----

    /** Which shelf of the rail is showing. */
    private val _shelf = MutableStateFlow(RailBucket.TODAY)
    val shelf: StateFlow<RailBucket> = _shelf.asStateFlow()

    fun setShelf(b: RailBucket) { _shelf.value = b }

    /**
     * The task the rail is holding up, waiting for a time — null when it is holding nothing.
     *
     * Tap-to-arm rather than drag, for the reason §14 names: a drag between two independently
     * scrolling surfaces is the one gesture here that can pass a test and fail a real finger. This
     * one cannot be dropped.
     */
    private val _armed = MutableStateFlow<RailTask?>(null)
    val armed: StateFlow<RailTask?> = _armed.asStateFlow()

    fun arm(task: RailTask?) { _armed.value = task }

    /**
     * The rail, or null until it has been read once. The calendar draws nothing in the tray for
     * null, so "Nothing due today" is never shown for a day that has things due.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val railReady: StateFlow<Map<RailBucket, List<RailTask>>?> =
        combine(dueDefId(), deadlineDefId()) { due, deadline -> due to deadline }
            .flatMapLatest { (due, deadline) ->
                // Both ids are per-install UUIDs and arrive through a Flow, so a fresh install that
                // has not finished seeding shows an empty rail rather than a wrong one.
                if (due == null || deadline == null) flowOf(emptyList())
                else container.db.propertyDao().railTasks(due, deadline)
            }
            // Bucketed against the real today — the rail answers "what is waiting" — plus, when the
            // day on screen is another day, a shelf of its own first. Its tasks without an hour
            // used to be repeated in a strip above the hours; that strip now holds all-day events
            // only, so this is where a day's tasks without an hour are said.
            .combine(_selected) { tasks, day -> railShelves(tasks, LocalDate.now(), zone, planning = day, order = container.taskOrder.current) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** [railReady] with "not read yet" read as empty, for readers that do not draw an empty state. */
    val rail: StateFlow<Map<RailBucket, List<RailTask>>> = railReady.map { it.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Blocks out [length] from [start] for a task — one sitting, no sheet.
     *
     * No naming step, deliberately: a sitting has no title of its own, it draws with the task's, so
     * the objection in §12 to creating blocks silently does not apply. What you dropped is what you
     * meant.
     *
     * It is written on **the task's own page**, right under the task. Two devices reading that file
     * see the plan beside the thing it is a plan for, and a page deleted takes its sittings with it
     * rather than leaving them pointing at nothing.
     */
    fun createSitting(taskId: String, start: java.time.LocalDateTime, length: java.time.Duration) {
        viewModelScope.launch {
            val page = pageOf(taskId) ?: container.nodes.inboxList()
            container.workspaces.writerFor(page).addEvent(
                pageId = page,
                event = ie.shoonya.yantra.data.format.EventRef(
                    id = "",
                    title = "",
                    time = ie.shoonya.yantra.data.format.EventTime(
                        start = start,
                        end = start.plus(length),
                        zone = null,
                        allDay = false,
                    ),
                    forTaskId = taskId,
                    // At the time, not before it. A sitting is not an appointment you have to travel
                    // to — the notification *is* the moment, and it arrives alongside the task
                    // appearing on the bar with its play button.
                    reminderMin = 0,
                ),
                afterId = taskId.takeIf { pageOf(it) == page },
            )
            _armed.value = null
        }
    }

    /** The list a node lives on, climbing past any task it is nested under. */
    private suspend fun pageOf(nodeId: String): String? {
        var at = container.db.nodeDao().byId(nodeId)?.parentId
        var hops = 0
        while (at != null && hops++ < 16) {
            val node = container.db.nodeDao().byId(at) ?: return null
            if (node.type == ie.shoonya.yantra.data.db.NodeType.LIST) return node.id
            at = node.parentId
        }
        return null
    }

    /**
     * Saves an event, creating it on the Inbox when it is new.
     *
     * The Inbox is where this app already puts a thing captured with no home — the same answer
     * quick-add gives — rather than inventing a `calendar/` area the file format has no notion of.
     * An event made from a page belongs to that page; one made from a month belongs nowhere in
     * particular, and "nowhere in particular" already has a name here.
     */
    fun save(existingId: String?, event: ie.shoonya.yantra.data.format.EventRef) {
        viewModelScope.launch {
            if (existingId == null) {
                val page = container.nodes.inboxList()
                container.workspaces.writerFor(page).addEvent(page, event)
            } else {
                // PLACED for the same reason a drag is: the sheet can change the hour, and the
                // block behind it is drawn from the index.
                container.workspaces.writerFor(existingId)
                    .editEvent(existingId, PLACED) { event.copy(id = existingId) }
            }
        }
    }

    fun delete(nodeId: String) {
        viewModelScope.launch { container.workspaces.writerFor(nodeId).removeBlock(nodeId) }
    }

    /** The event behind a day-list row, for the sheet to open on. */
    suspend fun eventFor(nodeId: String): ie.shoonya.yantra.data.format.EventRef? =
        container.nodes.eventRefFor(nodeId)

    /** A node's title, for the sheet to say whose time a sitting is. */
    suspend fun titleOf(nodeId: String): String? = container.nodes.byId(nodeId)?.title

    // ---- the week on a page ----

    /**
     * What each task on the week Home wears beyond its words — see [RowDress].
     *
     * Three small tables joined here once, rather than three lookups per row per frame: Home draws
     * tasks from every list at once, so nothing it shows is implied by where you are, and a row
     * has to say which list it came from the way a row in a smart list does.
     */
    val dress: StateFlow<Map<String, RowDress>> = combine(
        container.db.propertyDao().textValues(BuiltIns.PRIORITY_DEF_ID),
        container.nodes.inProgress(),
        container.taskOriginRows,
    ) { priorities, going, origins ->
        val out = HashMap<String, RowDress>()
        // The repository as a hue, and nothing at all while only one is open — the same rule the
        // calendar's blocks and the widget's rows already keep.
        val tints = workspaceTints()
        origins.forEach { o ->
            out[o.id] = RowDress(list = o.listName, workspace = tints[o.workspaceId])
        }
        priorities.forEach { p -> out[p.nodeId] = (out[p.nodeId] ?: RowDress()).copy(priority = p.value) }
        going.forEach { n -> out[n.id] = (out[n.id] ?: RowDress()).copy(inProgress = true) }
        out as Map<String, RowDress>
    }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        // Most writes change nothing a row wears; the map is equal and nothing need redraw.
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Each task's facts for its Week and rail row — the shared feed
     * ([ie.shoonya.yantra.ui.components.rowMetaFeed]). The row turns them into its line with
     * [ie.shoonya.yantra.ui.format.rowMetaParts] and the day heading it sits under — a pure call on
     * plain values, no lookup per row.
     */
    val weekMeta: StateFlow<Map<String, ie.shoonya.yantra.ui.components.RowMetaEntry>> =
        ie.shoonya.yantra.ui.components.rowMetaFeed(container)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** What the write-in line tints as you type: the labels and lists that already exist. */
    val knownLabels: StateFlow<List<ie.shoonya.yantra.data.db.LabelEntity>> = container.labels.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val knownLists: StateFlow<List<String>> = container.nodes.allLists()
        .map { lists ->
            lists.filter { it.type == ie.shoonya.yantra.data.db.NodeType.LIST }.mapNotNull { it.title }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Lines written on the page that the index has not drawn yet — see [PendingLine]. */
    private val _pending = MutableStateFlow<List<PendingLine>>(emptyList())
    val pending: StateFlow<List<PendingLine>> = _pending.asStateFlow()
    private var pendingKey = 0L

    fun setDone(nodeId: String, done: Boolean) {
        viewModelScope.launch { container.nodes.setDone(nodeId, done) }
    }

    /** The week page's swipe: the same in-progress write a list row's swipe makes. */
    fun setInProgress(nodeId: String, on: Boolean) {
        viewModelScope.launch { container.nodes.setInProgress(nodeId, on) }
    }

    /**
     * Writes a task on [day]'s line of the week Home — or on Someday's, when [day] is null.
     *
     * **The line is the date.** Something written under Thursday is due Thursday without saying so,
     * which is the whole reason to write it there. The capture grammar still reads the rest —
     * `call Sam 6pm #work !high ~Errands` — and a date typed out loud wins over the line it was
     * typed on, because saying it is more deliberate than where the caret happened to be.
     *
     * It goes through [ie.shoonya.yantra.data.repo.NodeRepository.captureTask], so it lands where
     * every other captured task lands: the list it names, or the Inbox.
     */
    /**
     * Who an `@` on a week line may name: everyone across the open repositories, as on Home's add
     * field — the line lands in the Inbox or the list it names, and capture checks the name
     * against that destination.
     */
    val assignable: StateFlow<List<String>> =
        kotlinx.coroutines.flow.flow {
            emit(
                ie.shoonya.yantra.data.people.assignableLogins(
                    personal = container.people.loginsFor(""),
                    shared = container.openWorkspaces()
                        .filter { it.id.isNotEmpty() }
                        .map { container.people.loginsFor(it.id) },
                )
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun write(text: String, day: LocalDate?) {
        val typed = text.trim()
        if (typed.isEmpty()) return
        // Read with the lists the field was tinting against, so the words held on the line while
        // the write lands are the words the task will have — `~Errands` already gone from them.
        val read = ie.shoonya.yantra.data.capture.CaptureParse.parse(typed, lists = knownLists.value, people = assignable.value)
        val saidADate = read.spans.any { it.kind == ie.shoonya.yantra.data.capture.Captured.Kind.DATE }
        val key = ++pendingKey
        _pending.value += PendingLine(key, day, read.title.ifBlank { typed })
        viewModelScope.launch {
            val id = container.nodes.captureTask(
                parentId = null,
                text = typed,
                labels = container.labels,
                properties = container.properties,
                // The same people the line tints, so a name that lit up is a name that assigns.
                people = container.people,
                zone = zone,
            )
            if (id == null) {
                _pending.value = _pending.value.filterNot { it.key == key }
                return@launch
            }
            _pending.value = _pending.value.map { if (it.key == key) it.copy(nodeId = id) else it }
            val writer = container.workspaces.writerFor(id)
            if (day != null && !saidADate) {
                writer.editTask(id, PLACED) { t ->
                    val value = read.time
                        ?.let { ie.shoonya.yantra.data.format.DueValue.At(day.atTime(it).atZone(zone).toInstant()) }
                        ?: ie.shoonya.yantra.data.format.DueValue.AllDay(day)
                    t.copy(due = t.due?.copy(value = value) ?: ie.shoonya.yantra.data.format.DueSpec(value))
                }
            }
            // Whatever capture itself deferred — a date it read, a priority — is owed to the index
            // now rather than in a couple of hundred milliseconds: the page draws from the index,
            // and the line is waiting on it.
            writer.flushIndex()
            // Long enough for the index to reach the screen; the page stops drawing a pending line
            // as soon as the real one is there, so this is only tidying up after the fact — and
            // the way out for a line that landed somewhere this week cannot show.
            kotlinx.coroutines.delay(PENDING_LINGER_MS)
            _pending.value = _pending.value.filterNot { it.key == key }
        }
    }

    /**
     * Moves a task to [day], or off the calendar altogether when [day] is null.
     *
     * A task with a time keeps its time: dragging "Call Sam 14:00" from Tuesday to Thursday is
     * about the day, and quietly dropping the hour would lose something nobody asked to change.
     * Reminders and a blocked-out length ride along untouched for the same reason.
     */
    fun moveTo(nodeId: String, day: LocalDate?) {
        viewModelScope.launch {
            container.workspaces.writerFor(nodeId).editTask(nodeId, PLACED) { t ->
                if (day == null) return@editTask t.copy(due = null)
                val spec = t.due
                val value = when (val was = spec?.value) {
                    is ie.shoonya.yantra.data.format.DueValue.At ->
                        ie.shoonya.yantra.data.format.DueValue.At(
                            day.atTime(was.instant.atZone(zone).toLocalTime()).atZone(zone).toInstant()
                        )
                    else -> ie.shoonya.yantra.data.format.DueValue.AllDay(day)
                }
                t.copy(due = spec?.copy(value = value) ?: ie.shoonya.yantra.data.format.DueSpec(value))
            }
        }
    }

    /**
     * A block now runs from [start] to [end].
     *
     * One method for all three grabs — dragged, stretched from the top, stretched from the foot —
     * because they are one fact about a block said three ways. It used to be two, a move and a
     * resize, and the two drifted: a screen recording showed the resize landing a beat later than
     * the move, and the only reason was that each had its own copy of the same write.
     *
     * A task carries the same fact differently: the due date is where it starts, and the length it
     * is blocked out for is how long. Both are written, so dragging a due task on the timeline says
     * the same thing about it that dragging an event says about an event.
     */
    fun spanTo(nodeId: String, start: java.time.LocalDateTime, end: java.time.LocalDateTime) {
        viewModelScope.launch {
            val writer = container.workspaces.writerFor(nodeId)
            val event = container.db.eventDao().byId(nodeId)
            if (event != null) {
                writer.editEvent(nodeId, PLACED) { e ->
                    e.copy(time = e.time.copy(start = start, end = maxOf(end, start)), raw = null)
                }
            } else {
                writer.editTask(nodeId, PLACED) { t ->
                    val spec = t.due ?: return@editTask t
                    val mins = java.time.Duration.between(start, end).toMinutes()
                    t.copy(
                        due = spec.movedTo(start, zone)
                            .copy(duration = if (mins > 0) java.time.Duration.ofMinutes(mins) else spec.duration),
                        raw = null,
                    )
                }
            }
        }
    }
}

/**
 * The same due date, moved to a new moment.
 *
 * An all-day due becomes a timed one when it is dragged onto an hour — putting it on the ruler at
 * half past two *is* saying it has a time now, and leaving it all-day would silently ignore the
 * drag.
 */
private fun ie.shoonya.yantra.data.format.DueSpec.movedTo(
    start: java.time.LocalDateTime,
    zone: ZoneId,
): ie.shoonya.yantra.data.format.DueSpec = copy(
    value = ie.shoonya.yantra.data.format.DueValue.At(start.atZone(zone).toInstant()),
)

/**
 * Putting a block somewhere is a structural change, not a text edit.
 *
 * A plain edit defers its reindex by a couple of hundred milliseconds, which is right for typing —
 * the letters are already on screen from the field's own state, so nothing is waiting on the index.
 * A calendar has no such second copy: **every block it draws comes from the index**, so a deferred
 * one means the block you just dropped springs back to where it was and arrives at its new hour a
 * beat later, or sits in the wrong place indefinitely if the next thing you do is drag it again and
 * restart the timer.
 *
 * The writer's own rule already said so — "creating, deleting, completing or *moving* a block
 * changes what the list contains, and that list is drawn from the index" — and a drag ends once, on
 * release, so the rebuild it costs is one, not one per frame.
 */
private val PLACED = ie.shoonya.yantra.data.sync.Change.STRUCTURAL

/** How long a written line is held after its write finished — see [CalendarViewModel.write]. */
private const val PENDING_LINGER_MS = 1500L

/** How much of the calendar is on screen. */
enum class CalendarMode(val label: String) {
    MONTH("Month"), WEEK("Week"), DAY("Day");
}
