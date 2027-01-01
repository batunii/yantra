package ie.shoonya.yantra.data.repo

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.data.capture.CaptureParse
import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.LabelEntity
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.db.NodeLabelEntity
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.PropertyDefEntity
import ie.shoonya.yantra.data.db.PropertyValueEntity
import ie.shoonya.yantra.data.db.SmartListDefEntity
import ie.shoonya.yantra.data.db.SystemKey
import ie.shoonya.yantra.data.filter.ApplyOnCreate
import ie.shoonya.yantra.data.filter.APPLY_LABEL
import ie.shoonya.yantra.data.filter.applyOnCreateFor
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterCompiler
import ie.shoonya.yantra.data.filter.completedVariant
import ie.shoonya.yantra.data.filter.FilterJson
import ie.shoonya.yantra.data.filter.inPlaces
import ie.shoonya.yantra.data.filter.parseFilter
import ie.shoonya.yantra.data.filter.workspacesAbsent
import ie.shoonya.yantra.data.filter.SortSpec
import ie.shoonya.yantra.data.filter.workspacesNamed
import ie.shoonya.yantra.data.filter.deriveApplyOnCreate
import ie.shoonya.yantra.data.rank.Rank
import ie.shoonya.yantra.data.format.EventRef
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.ImageRef
import ie.shoonya.yantra.data.format.InkRef
import ie.shoonya.yantra.data.format.Numbered
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.format.TaskStatus
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.Workspaces
import ie.shoonya.yantra.Trace
import ie.shoonya.yantra.data.sync.Change
import ie.shoonya.yantra.data.workspace.LabelDef
import ie.shoonya.yantra.data.workspace.SmartListDef
import ie.shoonya.yantra.data.format.DueSpec
import ie.shoonya.yantra.data.format.DueValue
import ie.shoonya.yantra.data.time.localDateOf
import ie.shoonya.yantra.data.time.localMidnight
import ie.shoonya.yantra.data.label.LabelPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.UUID

private fun now(): Long = System.currentTimeMillis()
private fun newId(): String = UUID.randomUUID().toString()

/** Where blocks that were sitting loose on a list get gathered, so nothing is lost. */
private const val STRAY_NOTES_TASK = "Notes"

/** Title given to a capture list that has to be created; also the pre-[SystemKey] fallback. */
private const val INBOX_TITLE = "Inbox"

/**
 * Reads come from the index; **writes go to the files.**
 *
 * That asymmetry is the whole architecture. Room is a fast, queryable picture of what the workspace
 * says, so observing it is exactly right; but nothing may enter it except by being written to a page
 * first, or the picture would start containing facts the repo does not — and the next reindex would
 * erase them with no error anywhere.
 */
class NodeRepository(private val db: AppDatabase, private val ws: Workspaces) {
    private val dao = db.nodeDao()

    fun topLevel() = dao.topLevel()
    fun allLists() = dao.allLists()
    suspend fun allListsOnce() = dao.allListsOnce()
    fun children(parentId: String) = dao.children(parentId)
    suspend fun childrenOnce(parentId: String) = dao.childrenOnce(parentId)
    fun observe(id: String) = dao.observe(id)
    suspend fun byId(id: String) = dao.byId(id)
    fun byIds(ids: List<String>) = dao.byIds(ids)

    /**
     * Somewhere a `[[` link could point, across every open workspace.
     *
     * A blank query is not "everything" — it is "the things worth offering before anyone has typed
     * anything", which SQL's `LIKE '%%'` already answers, ordered by the same rules. So the empty
     * case needs no branch here and the strip is useful the moment the brackets are typed.
     */
    suspend fun searchLinkTargets(query: String, limit: Int = 12) =
        dao.searchLinkTargets(query.trim(), limit)

    /**
     * Anywhere a home-screen widget can be pointed — see [ie.shoonya.yantra.data.db.NodeDao].
     *
     * A blank query is "the things worth offering before anyone has typed", which `LIKE '%%'`
     * already answers under the same ordering — so the picker is useful the moment it opens and
     * needs no separate branch for the empty case.
     */
    suspend fun searchBindable(query: String, limit: Int = 40) =
        dao.searchBindable(query.trim(), limit)
    fun listTaskCounts() = dao.listTaskCounts()
    fun childCountsUnder(parentId: String) = dao.childCountsUnder(parentId)
    fun childCountsFor(parentIds: List<String>) = dao.childCountsFor(parentIds)

    /**
     * Stable Today lookup, self-healing for databases whose migration backfill found nothing
     * (e.g. the list was recreated by hand). Returns null if the user deleted/renamed it —
     * callers fall back to Home; never recreate it here.
     */
    suspend fun todaySmartList(): NodeEntity? =
        dao.bySystemKey(SystemKey.TODAY)
            ?: dao.byTypeAndTitle(NodeType.SMART_LIST, "Today")?.also {
                // Self-heal writes the page, not the row: the key lives in frontmatter, and
                // stamping only the index would come undone at the next reindex.
                runCatching { ws.writerFor(it.id).setSystemKey(it.id, SystemKey.TODAY) }
            }

    /**
     * The capture list, by stable identity — the single answer to "where does a quick-add go".
     *
     * Unlike [todaySmartList] this always returns something: capture is a gesture that must not
     * fail or ask, so a missing Inbox is created rather than reported. The order matters — key
     * first, then title, then create — because it is the fallback that used to be the whole
     * lookup, and doing it top-level-only is what let a grouped or renamed Inbox be duplicated.
     * Whatever the title match finds adopts the key, so the ambiguity is resolved once.
     */
    suspend fun inboxList(): String {
        dao.bySystemKey(SystemKey.INBOX)?.let { return it.id }
        dao.byTypeAndTitle(NodeType.LIST, INBOX_TITLE)?.let {
            // As in [todaySmartList]: the page carries the key, so the page is what gets written.
            runCatching { ws.writerFor(it.id).setSystemKey(it.id, SystemKey.INBOX) }
            return it.id
        }
        return ws.primary().createTopLevel(NodeType.LIST, INBOX_TITLE, SystemKey.INBOX)
    }

    /** Create a Home group/banner (organizational container for lists & smart lists). */
    suspend fun createGroup(title: String, workspaceId: String? = null): String =
        writerFor(workspaceId).createTopLevel(NodeType.GROUP, title)

    /**
     * The writer for a workspace a caller has chosen, for the one case with nothing to infer from.
     *
     * Everything below the top level routes by its parent ([Workspaces.writerFor]) — a block belongs
     * to whichever repo its page is in, and there is no choice to make. A list or a group has no
     * parent, so the workspace is a real decision, and until now it was not one: every top-level
     * create went to [Workspaces.primary], which is the local workspace by construction. Adding a
     * second repo gave you no way to put anything in it.
     *
     * Null still means primary, for callers with no opinion. The UI always has one.
     */
    private fun writerFor(workspaceId: String?) =
        workspaceId?.let { ws.writer(it) } ?: ws.primary()

    /** Move a list/smart list into a group (or back to top level when [groupId] is null). */
    suspend fun moveToGroup(id: String, groupId: String?) {
        ws.writerFor(id).reparent(id, groupId)
    }

    /** Delete a group but keep its lists — they return to the top level. */
    suspend fun deleteGroup(id: String) {
        dao.childrenOnce(id).forEach { ws.writerFor(it.id).reparent(it.id, null) }
        ws.writerFor(id).removeBlock(id)
    }

    /** Ancestor chain of [id], ordered root → immediate parent (excludes the node itself). */
    suspend fun ancestors(id: String): List<NodeEntity> {
        val chain = ArrayList<NodeEntity>()
        var cursor = dao.byId(id)?.parentId
        var guard = 0
        while (cursor != null && guard++ < 64) {
            val parent = dao.byId(cursor) ?: break
            chain.add(parent)
            cursor = parent.parentId
        }
        return chain.asReversed()
    }

    /**
     * A block on a page, or a page of its own when there is no parent.
     *
     * `afterId` places the new line directly after that one; without it the line is appended. Order
     * is line position now, so there is no rank to compute — the index derives one on the way back.
     */
    suspend fun create(
        parentId: String?,
        type: String,
        title: String?,
        afterId: String? = null,
        indent: Int = 0,
        /** Which repo a *top-level* node is born into. Ignored otherwise — the parent decides. */
        workspaceId: String? = null,
    ): String =
        if (parentId == null) writerFor(workspaceId).createTopLevel(type, title)
        // Asked again on an empty answer: the page may have moved to another workspace while this
        // waited for it, and by now the index says where. See [WorkspaceWriter.addBlock].
        else ws.writerFor(parentId).addBlock(parentId, type, title, afterId, indent)
            .ifEmpty { ws.writerFor(parentId).addBlock(parentId, type, title, afterId, indent) }


    /**
     * Adds a picture to a page.
     *
     * The block's payload is the image's own id, not a path and never a `content://` URI — the file
     * sits beside the page as `<id>.jpg` and travels with the repo. Bytes first, block second, so a
     * page is never indexed while pointing at a picture that is not there yet.
     */
    suspend fun addImage(
        parentId: String,
        bytes: ByteArray,
        afterId: String? = null,
        indent: Int = 0,
    ): String {
        val id = java.util.UUID.randomUUID().toString()
        val writer = ws.writerFor(parentId)
        writer.writeImage(id, bytes)
        writer.addBlock(parentId, NodeType.IMAGE, id, afterId, indent)
        return id
    }

    /**
     * Writes a picture into the workspace that holds [parentId] and returns its id, without a block
     * for it — for a picture that stands as a list item (`- ![[image:<id>]]`, see ImageEmbed).
     */
    suspend fun saveImage(parentId: String, bytes: ByteArray): String {
        val id = java.util.UUID.randomUUID().toString()
        ws.writerFor(parentId).writeImage(id, bytes)
        return id
    }

    /** Where picture [name] of [nodeId]'s workspace lives on disk, if it is there. */
    suspend fun imageFileNamed(nodeId: String, name: String): java.io.File? {
        val node = dao.byId(nodeId) ?: return null
        return ws.store(node.workspaceId)?.imageFile(name)?.takeIf { it.exists() }
    }

    /**
     * Where an image block's picture lives on disk, or null if the block predates the workspace copy
     * and still names a `content://` URI.
     */
    suspend fun imageFile(nodeId: String): java.io.File? {
        val node = dao.byId(nodeId) ?: return null
        val name = node.title.orEmpty()
        if (name.isEmpty() || name.startsWith("content://")) return null
        return ws.store(node.workspaceId)?.imageFile(name)?.takeIf { it.exists() }
    }

    /** Re-files a task under a different list. What the share sheet's "change list" does. */
    /**
     * Moves a node onto another list, in this workspace or any other — CALENDAR_PLAN.md §28.
     *
     * One entry point for both, because the caller cannot reasonably be asked which kind of move it
     * is picking: a list picker shows every list the app has, and which repo each one lives in is
     * not something a person is thinking about when they file something.
     */
    /**
     * The colour a list wears, or null to take it off.
     *
     * [Change.STRUCTURAL] because every row drawing this list is drawn from the index, and a colour
     * that arrived a beat after the tap would read as the tap having missed.
     */
    suspend fun setListColor(listId: String, color: String?) {
        ws.writerFor(listId).editPage(listId, ie.shoonya.yantra.data.sync.Change.STRUCTURAL) {
            it.copy(color = color)
        }
    }

    /**
     * The emoji a list wears, or null to go back to its drawn mark.
     *
     * Cleaned here rather than at the field, so every route in — the grid, the keyboard, a page
     * written by a future version of the app — lands the same single character in the file. See
     * [ie.shoonya.yantra.data.format.ListIcon.clean].
     *
     * [Change.STRUCTURAL] for the same reason as the colour: every row drawing this list is drawn
     * from the index, and a glyph that appeared a beat after the tap would read as a missed tap.
     */
    /**
     * Whether a list sits at the top of Home.
     *
     * Written explicitly either way — `pinned: true` *and* `pinned: false* both go in the file —
     * because absence is not "no", it is "never asked", and that still means the old rule of every
     * ungrouped smart list. Unpinning Today has to be recorded as a decision or the next reindex
     * would put it straight back.
     *
     * [Change.STRUCTURAL] like the colour and the glyph: Home is drawn from the index, and a row
     * that moved a beat after the tap would read as the tap having missed.
     */
    suspend fun setPinned(listId: String, pinned: Boolean) {
        ws.writerFor(listId).editPage(listId, ie.shoonya.yantra.data.sync.Change.STRUCTURAL) {
            it.copy(pinned = pinned)
        }
    }

    suspend fun setListIcon(listId: String, icon: String?) {
        val cleaned = ie.shoonya.yantra.data.format.ListIcon.clean(icon)
        ws.writerFor(listId).editPage(listId, ie.shoonya.yantra.data.sync.Change.STRUCTURAL) {
            it.copy(icon = cleaned)
        }
    }

    suspend fun moveToList(taskId: String, listId: String) {
        ws.moveAcross(taskId, listId)
    }

    /**
     * Moves a selection to the end of another list, as one operation — see [Workspaces.moveNodes].
     *
     * Each node takes what is indented under it, they arrive in the order they were in, and the
     * destination may be in another workspace. Returns how many of [ids] moved.
     */
    suspend fun moveNodes(ids: List<String>, targetListId: String): Int =
        ws.moveNodes(ids, targetListId)

    /**
     * Deletes a selection — see [WorkspaceWriter.removeLines]: one write per page, one commit per
     * workspace, every id resolved before anything moves. Today and Inbox are not lines and never
     * go, as with [delete]. Returns how many lines went.
     */
    suspend fun deleteNodes(ids: List<String>): Int =
        byWriter(ids.filterNot { SystemKey.isProtected(dao.byId(it)?.systemKey) })
            .entries.sumOf { (writer, mine) -> writer.removeLines(mine) }

    /** Ticks every open task in a selection, one write per page — see [WorkspaceWriter.completeTasks]. */
    suspend fun completeTasks(ids: List<String>): Int =
        byWriter(ids).entries.sumOf { (writer, mine) -> writer.completeTasks(mine) }

    /** A selection as markdown lines, for the clipboard — see [WorkspaceWriter.copyLines]. */
    suspend fun copyLines(ids: List<String>): String =
        byWriter(ids).entries.map { (writer, mine) -> writer.copyLines(mine) }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    /** Words selected across a page's blocks, as markdown — see [WorkspaceWriter.copyTextRange]. */
    suspend fun copyTextRange(startId: String, startOffset: Int, endId: String, endOffset: Int): String =
        ws.writerFor(startId).copyTextRange(startId, startOffset, endId, endOffset)

    /** Deletes or marks words selected across a page's blocks, in one write. */
    suspend fun editTextRange(
        startId: String, startOffset: Int, endId: String, endOffset: Int,
        edit: ie.shoonya.yantra.data.workspace.WorkspaceWriter.RangeEdit,
    ): Boolean = ws.writerFor(startId).editTextRange(startId, startOffset, endId, endOffset, edit)

    /** [ids] by the workspace that writes them, keeping the order they were given in. */
    private suspend fun byWriter(ids: List<String>): Map<ie.shoonya.yantra.data.workspace.WorkspaceWriter, List<String>> {
        val out = LinkedHashMap<ie.shoonya.yantra.data.workspace.WorkspaceWriter, MutableList<String>>()
        ids.distinct().forEach { id -> out.getOrPut(ws.writerFor(id)) { ArrayList() } += id }
        return out
    }

    /**
     * The event behind a node, as the block it is written as — CALENDAR_PLAN.md §28.
     *
     * Here rather than on a view model because two screens now need the same answer: the calendar,
     * where a tap on a block opens the sheet, and an event's own page, where the header is the way
     * in. Two copies of this drifted once already — `forTaskId` was dropped from one of them, and a
     * sitting quietly became an ordinary untitled event the first time anybody nudged its start.
     */
    suspend fun eventRefFor(nodeId: String): ie.shoonya.yantra.data.format.EventRef? =
        db.eventDao().byId(nodeId)?.let { row ->
            ie.shoonya.yantra.data.format.EventRef(
                id = row.nodeId,
                title = byId(nodeId)?.title.orEmpty(),
                time = ie.shoonya.yantra.data.format.EventTime(
                    start = java.time.LocalDateTime.parse(row.startLocal),
                    end = java.time.LocalDateTime.parse(row.endLocal),
                    zone = row.zone?.let { java.time.ZoneId.of(it) },
                    allDay = row.allDay,
                ),
                rrule = row.rrule,
                cancelled = row.cancelled,
                location = row.location,
                reminderMin = row.reminderMin,
                color = row.color,
                forTaskId = row.forNodeId,
            )
        }

    /**
     * Writes an event back to the line it came from.
     *
     * [Change.STRUCTURAL] rather than a deferred edit: the sheet can change the hour, and every
     * block that draws this event is drawn from the index. A deferred reindex here is the
     * two-hundred-millisecond spring-back that a screen recording caught on a drag.
     */
    suspend fun saveEvent(nodeId: String, event: ie.shoonya.yantra.data.format.EventRef) {
        ws.writerFor(nodeId).editEvent(nodeId, ie.shoonya.yantra.data.sync.Change.STRUCTURAL) {
            event.copy(id = nodeId)
        }
    }

    /**
     * Creates a task from a line of typing, applying whatever the line turned out to say.
     *
     * One path, so every capture surface behaves identically — the quick-add bar, the create sheet,
     * the widget and the share target should not each have their own idea of what "tomorrow" means.
     *
     * Ordering is deliberate: the task exists after the first call, so a failure in any of the
     * property writes afterwards leaves a task with less on it rather than no task at all. Capture is
     * the thing that must not be lost; a due date is a nicety by comparison.
     */
    /**
     * Where a captured line goes: the list it named, else where it was typed, else nothing.
     *
     * A named list wins over wherever this was typed: saying where it goes is the whole point of
     * saying it. A name the workspace does not have is made, rather than refused — otherwise filing
     * into a new list means leaving capture to go and create it first, which is the interruption
     * this whole path exists to remove. The field offers the lists that already match before it
     * comes to this, so a typo is visible rather than silently made real.
     */
    private suspend fun destinationFor(
        parsed: ie.shoonya.yantra.data.capture.Captured,
        lists: List<NodeEntity>,
        parentId: String?,
    ): String? = parsed.list
        ?.let { name ->
            lists.firstOrNull { it.title.equals(name, ignoreCase = true) }?.id
                ?: if (parsed.listIsNew) create(null, NodeType.LIST, name) else null
        }
        ?: parentId

    /**
     * Turns every `[[Call Bob]]` on the line into the id it names, where exactly one task answers.
     *
     * **Exactly one.** Two tasks called "Call Bob" is an ordinary Tuesday, and picking either is
     * how a link comes to point somewhere nobody meant. An ambiguous name is left as the characters
     * it is, which reads as text and links to nothing — the same bargain a `~list` that matches
     * nothing already strikes. This is also why resolving by name is safe *here* and refused in the
     * file format: here a person is watching the words change as they type them.
     */
    suspend fun linkIdsFor(text: String): Map<String, String> {
        val names = CaptureParse.linkNames(text)
        if (names.isEmpty()) return emptyMap()
        return names.mapNotNull { name ->
            val hits = dao.searchLinkTargets(name, limit = 3)
                .filter { it.title.equals(name, ignoreCase = true) }
            hits.singleOrNull()?.let { name.lowercase() to it.id }
        }.toMap()
    }

    suspend fun captureTask(
        parentId: String?,
        text: String,
        labels: LabelRepository,
        properties: PropertyRepository,
        /**
         * Who may be assigned, per workspace. Null leaves `@name` in the title, which is the right
         * answer for a caller with no directory to check against — see [Captured.assignee].
         */
        people: ie.shoonya.yantra.data.people.People? = null,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): String? {
        // The lists this workspace has, so "~ Groceries" can be matched rather than guessed at.
        val lists = dao.allListsOnce()
        val listNames = lists.mapNotNull { it.title }

        // Read twice, and the order is forced rather than lazy. Which people may be assigned is a
        // question about the *destination* repository, and the destination is not known until the
        // line has been read far enough to see whether it names a list. So the first pass answers
        // only "where does this go" — nothing about it depends on people or links — and the second
        // does the real reading with that answer in hand. Both passes are pure and cheap.
        val routing = CaptureParse.parse(text, lists = listNames)
        val destination = destinationFor(routing, lists, parentId)
        val workspaceId = destination?.let { dao.byId(it)?.workspaceId } ?: ""

        val parsed = CaptureParse.parse(
            text,
            lists = listNames,
            people = people?.loginsFor(workspaceId).orEmpty(),
            links = linkIdsFor(text),
        )
        if (parsed.title.isBlank()) return null

        // A named list wins over wherever this was typed: saying where it goes is the whole point of
        // saying it. A name the workspace does not have is made, rather than refused — otherwise
        // filing into a new list means leaving capture to go and create it first, which is the
        // interruption this whole path exists to remove. The field offers the lists that already
        // match before it comes to this, so a typo is visible rather than silently made real.
        val landsIn = destination ?: inboxList()

        val id = create(landsIn, NodeType.TASK, parsed.title)
        applyCaptured(id, parsed, labels, properties, zone)
        return id
    }

    /**
     * Writes what a line turned out to say onto a task that already exists.
     *
     * Split from [captureTask] because a smart list creates its task another way — through the
     * rule's own apply-on-create — and still has to honour the same line. Two copies of these five
     * writes already existed, one here and one in the smart list's screen, and the widget needed a
     * third; the day one of them learned a new field the others would not have.
     *
     * Ordering as in [captureTask]: the task exists first, so a failure here leaves a task with
     * less on it rather than no task.
     */
    suspend fun applyCaptured(
        id: String,
        parsed: ie.shoonya.yantra.data.capture.Captured,
        labels: LabelRepository,
        properties: PropertyRepository,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ) {
        parsed.dueAt()?.let { at ->
            properties.setDue(
                id,
                at.atZone(zone).toInstant().toEpochMilli(),
                hasTime = parsed.time != null,
                // A time typed into capture ("call the bank 3pm") is the same promise as one picked
                // in the Due sheet, which starts at "On time" — so it gets the same reminder rather
                // than arriving silently.
                reminderOffsets = if (parsed.time != null) listOf(0) else emptyList(),
            )
        }
        parsed.priority?.let { properties.setValue(id, BuiltIns.PRIORITY_DEF_ID, text = it) }
        parsed.assignee?.let { properties.setValue(id, BuiltIns.ASSIGNEE_DEF_ID, text = it) }
        // Through the same word rule the picker uses, so `#work` typed here and "work" picked there
        // are one tag. A token that is nothing once cleaned (`#[`) is not a label.
        parsed.labels.map(LabelCanon::wordFor).filter { it.isNotEmpty() }
            .forEach { name -> labels.attach(id, labels.getOrCreate(name).id) }
    }

    /**
     * Creates a task through a smart list, reading the line the way every other capture does.
     *
     * A smart list is a view, so the task lands in exactly one workspace — its home list's — and
     * that is where `@name` has to be checked, whatever is on screen. The list's own apply-on-create
     * lands first (a task added to Today is due today) and anything typed on the line overrides it,
     * because an explicit "friday" must beat the list's default rather than lose to it.
     *
     * Null when the list has nowhere to put a task, or the line is nothing but tokens.
     */
    suspend fun captureIntoSmartList(
        def: SmartListDefEntity,
        text: String,
        smartLists: SmartListRepository,
        labels: LabelRepository,
        properties: PropertyRepository,
        people: ie.shoonya.yantra.data.people.People? = null,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): String? {
        val homeWorkspace = def.homeParentId?.let { dao.byId(it)?.workspaceId }.orEmpty()
        val parsed = CaptureParse.parse(
            text,
            people = people?.loginsFor(homeWorkspace).orEmpty(),
            links = linkIdsFor(text),
        )
        if (parsed.title.isBlank()) return null
        val id = smartLists.addTask(def, parsed.title) ?: return null
        // The rule's labels, by id: the list says "has #bug", so the task it makes has #bug.
        applyOnCreateFor(def.filterJson, def.applyOnCreateJson)
            .filter { it.defId == APPLY_LABEL }
            .mapNotNull { it.text }
            .forEach { labelId -> runCatching { labels.attach(id, labelId) } }
        applyCaptured(id, parsed, labels, properties, zone)
        return id
    }

    /**
     * Reads a task line just written on a page the way capture reads a line: "call mom friday 6pm"
     * becomes "call mom", due Friday at six.
     *
     * Only ever for a line made in this sitting and only once, when you leave it. A title that
     * already existed is somebody's words, and "Meeting at 6pm" must not lose its time to an edit
     * of its spelling. Not lists: a line on a page is already where it was written, and `~` moving
     * it elsewhere from under the caret would be a surprise. The text is the field's, handed in,
     * because the index may not have caught up with the last keystroke.
     */
    suspend fun readWrittenLine(
        id: String,
        text: String,
        labels: LabelRepository,
        properties: PropertyRepository,
        people: ie.shoonya.yantra.data.people.People? = null,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ) {
        val node = dao.byId(id) ?: return
        if (node.type != NodeType.TASK) return
        val parsed = CaptureParse.parse(
            text,
            people = people?.loginsFor(node.workspaceId).orEmpty(),
            links = linkIdsFor(text),
        )
        if (!parsed.hasAnything || parsed.title.isBlank()) return
        if (parsed.title != text) rename(id, parsed.title)
        applyCaptured(id, parsed, labels, properties, zone)
    }

    /** Fast capture: new task into the Inbox. */
    suspend fun quickCaptureToInbox(title: String): String =
        create(inboxList(), NodeType.TASK, title)

    /**
     * Renames a node — except Today and Inbox, whose names are fixed.
     *
     * A top-level list is not a line on anyone's page; it *is* a page, and its name is that page's
     * title. This only ever edited lines — it looked the node up as a line on its parent's page, and
     * a list with no parent has no such line — so renaming a list from Home did nothing at all.
     */
    suspend fun rename(id: String, title: String?) {
        val node = dao.byId(id) ?: return
        if (SystemKey.isProtected(node.systemKey)) return
        val writer = ws.writerFor(id)
        if (node.parentId == null) writer.editPage(id) { it.copy(title = title.orEmpty()) }
        else writer.editBlock(id) { renamed(it, title.orEmpty()) }
    }

    suspend fun setDone(id: String, done: Boolean) = ws.writerFor(id).editTask(id, Change.STRUCTURAL) {
        // Completion supersedes being started: a finished task is not still being worked on, and
        // the two were never allowed to be true at once.
        //
        // The day is stamped here and cleared on reopening, so a task can never claim to have been
        // finished on a day it was not — and so the app can finally answer how long something has
        // been done, which archiving needs and nothing could ask before.
        it.copy(
            status = if (done) TaskStatus.DONE else TaskStatus.OPEN,
            doneAt = if (done) java.time.LocalDate.now() else null,
            // Finished is finished for everybody on it.
            startedBy = emptyList(),
        )
    }

    /** Everything on the go, newest first — see [setInProgress]. */
    fun inProgress() = dao.inProgress()

    /**
     * The middle state: picked up, not finished.
     *
     * Deliberately **not** limited to one. Having several things on the go is the ordinary shape of
     * a day, and an app that refuses to record it makes you choose which of your started tasks to
     * lie about. What there is only one of is the focus session — a clock you commit to — and that
     * limit lives where the clock does, in [ie.shoonya.yantra.domain.FocusTimer].
     */
    suspend fun setInProgress(id: String, inProgress: Boolean) {
        val writer = ws.writerFor(id)
        // Null in Personal and wherever nobody is signed in: there, in progress is what it always
        // was, one flag for whoever is looking.
        val me = writer.signedIn()
        writer.editTask(id) { t ->
            if (t.status == TaskStatus.DONE) return@editTask t
            val on = t.startedBy.takeIf { t.status == TaskStatus.IN_PROGRESS }.orEmpty()
            if (inProgress) {
                t.copy(
                    status = TaskStatus.IN_PROGRESS,
                    startedBy = if (me == null || on.any { it.equals(me, ignoreCase = true) }) on else on + me,
                )
            } else {
                // Putting it down takes *you* off it. Somebody else still on it keeps it going.
                val left = if (me == null) emptyList() else on.filterNot { it.equals(me, ignoreCase = true) }
                t.copy(
                    status = if (left.isEmpty()) TaskStatus.OPEN else TaskStatus.IN_PROGRESS,
                    startedBy = left,
                )
            }
        }
    }

    /**
     * Device-local, and therefore the one write that stays in Room.
     *
     * Whether a section is folded is about this screen, not about the work. Syncing it would collapse
     * a list on the laptop because it was collapsed on the phone, so it is deliberately not in the
     * file — which also means a reindex forgets it, which is the correct amount of memory for it.
     */
    suspend fun setCollapsed(id: String, collapsed: Boolean) = dao.setCollapsed(id, collapsed, now())

    suspend fun normalizeIndents(parentId: String) = ws.writerFor(parentId).normalizeIndents(parentId)

    /** Sets a block's visual indentation, then re-clamps the run around it. */
    suspend fun setIndent(node: NodeEntity, indent: Int) {
        val parentId = node.parentId ?: return
        ws.writerFor(node.id).editBlock(node.id) { indented(it, indent.coerceAtLeast(0)) }
        normalizeIndents(parentId)
    }

    /** Returns the id the block ends up with — converting to a task mints it a real one. */
    suspend fun setType(id: String, type: String): String = ws.writerFor(id).convertBlock(id, type)

    /** Deletes a node and everything under it — except Today and Inbox, which stay. */
    suspend fun delete(id: String) {
        if (SystemKey.isProtected(dao.byId(id)?.systemKey)) return
        ws.writerFor(id).removeBlock(id)
    }

    suspend fun moveUp(node: NodeEntity) = moveBy(node, -1)

    suspend fun moveDown(node: NodeEntity) = moveBy(node, +1)

    private suspend fun moveBy(node: NodeEntity, delta: Int) {
        val parentId = node.parentId ?: return
        val siblings = dao.childrenOnce(parentId)
        val at = siblings.indexOfFirst { it.id == node.id }
        val to = at + delta
        if (at < 0 || to !in siblings.indices) return
        ws.writerFor(node.id).moveBlock(node.id, to)
        normalizeIndents(parentId)
    }

    /**
     * Drops [node] at [toIndex] among its siblings — the commit half of a drag.
     *
     * Among the siblings **its page shows**, because that is the list the drag was made in and the
     * only one the finger knows anything about. A task's page, and an event's, shows every line. A
     * list shows its tasks and events and keeps anything else written on it out of sight, so there
     * the index has to be read against those alone or the drop lands somewhere else in the file.
     */
    suspend fun moveToIndex(node: NodeEntity, toIndex: Int) {
        val parentId = node.parentId ?: return
        val document = dao.byId(parentId)?.type.let { it == NodeType.TASK || it == NodeType.EVENT }
        ws.writerFor(node.id).moveBlock(
            node.id, toIndex,
            // Exactly what a list page shows, so the index the drag reports is counted in the same
            // rows: its tasks, and its events except sittings (an event that is time set aside for
            // one of its tasks — the task's own row already stands for it, so the page hides it).
            // Counting sittings here and not there put every drop past one a row or more off, and
            // a task with sittings above it — a task you are working on, typically — landed at the
            // top whatever slot you let it go in.
            shown = if (document) null else { b -> b is TaskRef || (b is EventRef && b.forTaskId == null) },
        )
        // A block dragged above the line it was indented under has to come back to a legal depth.
        normalizeIndents(parentId)
    }

}

private fun renamed(b: Block, text: String): Block = when (b) {
    is TaskRef -> b.copy(title = text)
    is Heading -> b.copy(text = text)
    is Bullet -> b.copy(text = text)
    is Numbered -> b.copy(text = text)
    is Prose -> b.copy(text = text)
    is ImageRef -> b.copy(uri = text)
    is EventRef -> b.copy(title = text)
    is InkRef -> b
}

private fun indented(b: Block, indent: Int): Block = when (b) {
    is TaskRef -> b.copy(indent = indent)
    is Heading -> b.copy(indent = indent)
    is Bullet -> b.copy(indent = indent)
    is Numbered -> b.copy(indent = indent)
    is Prose -> b.copy(indent = indent)
    is ImageRef -> b.copy(indent = indent)
    is EventRef -> b.copy(indent = indent)
    is InkRef -> b.copy(indent = indent)
}

@Serializable
data class SelectOption(val name: String, val color: Long? = null)

@Serializable
data class SelectConfig(val options: List<SelectOption> = emptyList())

/**
 * Property values live on the task's line, so setting one rewrites the page that holds it. The
 * defs themselves are the workspace registry and are read-only from here.
 */

class PropertyRepository(private val db: AppDatabase, private val ws: Workspaces) {
    private val dao = db.propertyDao()

    fun defs() = dao.defs()
    suspend fun defsOnce() = dao.defsOnce()
    fun builtInDefs() = dao.builtInDefs()
    suspend fun builtInDefsOnce() = dao.builtInDefsOnce()
    fun valuesForNode(nodeId: String) = dao.valuesForNode(nodeId)
    fun valuesUnder(parentId: String) = dao.valuesUnder(parentId)


    /**
     * Sets one built-in on a task. Which field it becomes is decided by the def, not by the caller,
     * because the line has a slot per meaning rather than a row per column.
     */
    suspend fun setValue(
        nodeId: String,
        defId: String,
        text: String? = null,
        number: Double? = null,
        date: Long? = null,
        bool: Boolean? = null,
    ) = ws.writerFor(nodeId).editTask(nodeId) { t ->
        when (defId) {
            BuiltIns.PRIORITY_DEF_ID -> t.copy(priority = text)
            BuiltIns.ASSIGNEE_DEF_ID -> t.copy(assignee = text)
            BuiltIns.DEADLINE_DEF_ID -> t.copy(deadline = date?.let { localDateOf(it) })
            BuiltIns.DUE_DEF_ID ->
                t.copy(due = date?.let { dueSpec(it, bool == true, listOfNotNull(number?.toInt())) })
            else -> t
        }
    }

    suspend fun dueDef(): PropertyDefEntity? =
        dao.builtInDefsOnce().firstOrNull { it.name.equals(BuiltIns.DUE_NAME, ignoreCase = true) }

    /**
     * Due, in the encoding [BuiltIns] documents: an exact instant when [hasTime], otherwise the
     * calendar day. The file distinguishes the two natively — a date has no `T` in it — so the
     * hasTime flag stops being a separate column and becomes a property of the value itself.
     */
    suspend fun setDue(nodeId: String, dateMillis: Long, hasTime: Boolean, reminderOffsets: List<Int>) =
        ws.writerFor(nodeId).editTask(nodeId) {
            it.copy(due = dueSpec(dateMillis, hasTime, reminderOffsets))
        }

    suspend fun setDeadline(nodeId: String, dateMillis: Long) =
        ws.writerFor(nodeId).editTask(nodeId) { it.copy(deadline = localDateOf(dateMillis)) }

    suspend fun clearValue(nodeId: String, defId: String) = ws.writerFor(nodeId).editTask(nodeId) { t ->
        when (defId) {
            BuiltIns.PRIORITY_DEF_ID -> t.copy(priority = null)
            BuiltIns.ASSIGNEE_DEF_ID -> t.copy(assignee = null)
            BuiltIns.DEADLINE_DEF_ID -> t.copy(deadline = null)
            BuiltIns.DUE_DEF_ID -> t.copy(due = null)
            else -> t
        }
    }

    private fun dueSpec(millis: Long, hasTime: Boolean, reminders: List<Int>) = DueSpec(
        if (hasTime) DueValue.At(java.time.Instant.ofEpochMilli(millis))
        else DueValue.AllDay(localDateOf(millis)),
        DueSpec.reminders(reminders),
    )

}

/**
 * A label is a name on a task's line and a colour in the workspace registry — two files, two
 * different reasons. Attaching writes the line; recolouring writes the registry.
 */
class LabelRepository(private val db: AppDatabase, private val ws: Workspaces) {
    private val dao = db.labelDao()

    /** One label per tag name — see [LabelCanon]. What every picker offers. */
    fun all() = dao.all().map(LabelCanon::distinct)

    /** Every row's id to the label that speaks for its tag. What chips resolve attachments with. */
    fun byAnyId() = dao.all().map(LabelCanon::byId)

    suspend fun allOnce() = LabelCanon.distinct(dao.allOnce())
    fun forNode(nodeId: String) = dao.forNode(nodeId)
    fun forChildrenOf(parentId: String) = dao.forChildrenOf(parentId)
    fun allNodeLabels() = dao.allNodeLabels()

    /**
     * Reuses an existing label by name, or registers a new one.
     *
     * Matching is case-insensitive because people type tags casually, but the registry's spelling
     * wins — `#Sync` and `#sync` are one tag, spelled the way it was first written.
     */
    suspend fun getOrCreate(name: String, color: Long? = null): LabelEntity {
        // A tag is one word — see [LabelCanon.wordFor]. Done here, at the only door a tag is
        // minted through, so no screen has to remember to.
        val trimmed = LabelCanon.wordFor(name)
        require(trimmed.isNotEmpty()) { "a label needs a name" }
        // Any workspace's row for the name will do, as the one that speaks for it: a tag that
        // exists anywhere is reused rather than registered again beside itself.
        LabelCanon.distinct(dao.allOnce()).firstOrNull { LabelCanon.key(it.name) == LabelCanon.key(trimmed) }
            ?.let { return it }
        // The index said no. The file is asked again, under its lock, before anything is written:
        // the index is a moment behind a write that has not been rebuilt, and "not there yet" is
        // how one name came to be registered twice. See [WorkspaceWriter.labelNamed].
        val store = ws.primaryStore()
        val def = ws.primary().labelNamed(
            trimmed,
            // The least-worn colour, not only the name's hash: five hashed colours put two and three
            // of a dozen labels in the same one (yantra-tasks, 2026-12-22).
            color ?: LabelPalette.freshFor(trimmed, LabelCanon.distinct(dao.allOnce()).map { it.color }),
        )
        return dao.byName(def.name)
            ?: LabelEntity(def.id, store.id, def.name, def.color, now(), now())
    }

    suspend fun attach(nodeId: String, labelId: String) {
        val name = dao.allOnce().firstOrNull { it.id == labelId }?.name ?: return
        ws.writerFor(nodeId).editTask(nodeId) {
            if (name in it.labels) it else it.copy(labels = it.labels + name)
        }
    }

    suspend fun detach(nodeId: String, labelId: String) {
        val name = dao.allOnce().firstOrNull { it.id == labelId }?.name ?: return
        ws.writerFor(nodeId).editTask(nodeId) { it.copy(labels = it.labels - name) }
    }

    /**
     * How many tasks carry a label, so a delete can say what it is about to take.
     *
     * Asked before the deletion rather than reported after it: "this is on 7 tasks" is a question
     * somebody can answer, and "that was on 7 tasks" is not.
     */
    suspend fun usageCount(labelId: String): Int = dao.countUsage(sameTagIds(labelId))

    /** Every workspace's row id for the tag [labelId] names, [labelId] included. */
    private suspend fun sameTagIds(labelId: String): List<String> {
        val rows = dao.allOnce()
        val name = rows.firstOrNull { it.id == labelId }?.name ?: return listOf(labelId)
        return rows.filter { LabelCanon.key(it.name) == LabelCanon.key(name) }.map { it.id }
    }

    /**
     * Deletes a label everywhere — the registry, and the tag on every task.
     *
     * Every workspace, not only the one that owns the registry entry: the same tag can have been
     * typed on a line in any repo the device has open, and a delete that left those behind would
     * see the label reappear the moment that repo was reindexed.
     */
    suspend fun deleteLabel(labelId: String): Int {
        val name = dao.allOnce().firstOrNull { it.id == labelId }?.name ?: return 0
        return ws.all.sumOf { store -> ws.writer(store.id)?.deleteLabel(name) ?: 0 }
    }

    /**
     * Recolour a label. Null clears it back to the neutral chip.
     *
     * **Into the workspace that owns the label, not into whichever one happens to be first.**
     *
     * This wrote through `primary()` whatever it was recolouring, so picking a colour for a tag on
     * a task in another repo put *that repo's* label id into Personal's registry. Rebuilding
     * Personal then read it as Personal's own definition of that name — and `label`'s primary key
     * is the id, its insert is REPLACE, and `node_label` cascades from `label`. The real row was
     * deleted to make room and every attachment of the tag went with it, in a repo that had not
     * changed and so was not going to be rebuilt. On the phone: tap a swatch, and the tag is off
     * the task, staying off until the next cold start rebuilds from the files. Nothing was ever
     * lost — the tag is a word on a line in the page, and the page was never touched — but a chip
     * that vanishes when you recolour it is indistinguishable from one that was.
     *
     * The id names its owner, which is the one part of a label row nobody else's file can rewrite.
     * A workspace this device has not opened cannot be written to at all, so the colour is refused
     * out loud rather than redirected somewhere it would do harm.
     *
     * **Every workspace that has the tag, each into its own registry.** A tag is one name however
     * many repos it was typed in, so one colour: recolouring only the row that was tapped left the
     * same tag in two colours side by side in any view that gathers across workspaces.
     */
    suspend fun setColor(labelId: String, color: Long?) {
        val rows = dao.allOnce()
        val existing = rows.firstOrNull { it.id == labelId } ?: return
        rows.filter { LabelCanon.key(it.name) == LabelCanon.key(existing.name) }.forEach { row ->
            val owner = WorkspaceReconciler.ownerOf(row.id) ?: row.workspaceId
            val writer = ws.writer(owner) ?: run {
                Trace.warn("label", "cannot recolour ${Trace.id(row.id)}: its workspace is not open")
                return@forEach
            }
            writer.upsertLabel(LabelDef(id = row.id, name = row.name, color = color))
        }
    }

}

class SmartListRepository(
    private val db: AppDatabase,
    private val ws: Workspaces,
    /** Who "assigned to me" means on this device, asked afresh for each query. */
    private val viewer: () -> ie.shoonya.yantra.data.filter.Viewer = { ie.shoonya.yantra.data.filter.Viewer.NONE },
    /**
     * The workspaces open on this device, each with its `owner/name`. A rule names a workspace by
     * an id only the device that wrote it uses, so every rule is read through this first.
     */
    private val places: () -> List<ie.shoonya.yantra.data.filter.Place> = { emptyList() },
    /** The device's chosen [ie.shoonya.yantra.data.filter.TaskOrder]; a change re-runs every open query. */
    private val order: kotlinx.coroutines.flow.StateFlow<ie.shoonya.yantra.data.filter.TaskOrder> =
        kotlinx.coroutines.flow.MutableStateFlow(ie.shoonya.yantra.data.filter.TaskOrder.AS_WRITTEN),
) {
    private fun read(def: SmartListDefEntity): Filter = parseFilter(def.filterJson).inPlaces(places())

    private val dao = db.smartListDao()
    private val nodeDao = db.nodeDao()
    private val propertyDao = db.propertyDao()

    fun observeDef(nodeId: String) = dao.observe(nodeId)
    suspend fun defById(nodeId: String) = dao.byId(nodeId)

    /**
     * Read side: compile filter_json -> SQL and observe. Recompiled per call so relative dates stay fresh.
     *
     * Unfenced on purpose. This used to hand the compiler the definition's own workspace, which
     * meant a rule could only ever see the repo its file happened to sit in — so a task due today in
     * another workspace could not appear in Today, whatever Today's rule said. The compiler's own
     * note already knew better: null "spans all of them, which is what a unified Today wants".
     *
     * What that fence protected is real — a rule must not quietly gather repos it never meant to —
     * but it stated the rule in the wrong place. A view that means one workspace says so with
     * [Filter.InWorkspace], which is legible, editable, and travels with the definition instead of
     * being inferred from a directory. Scope by containment ([SmartListDefEntity.scopeRootId]) is
     * unaffected and still implies a workspace, because a subtree cannot cross repos.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun query(def: SmartListDefEntity): Flow<List<NodeEntity>> = order.flatMapLatest { o ->
        val filter = read(def)
        val sort = def.sortJson
            ?.let { FilterJson.decodeFromString(ListSerializer(SortSpec.serializer()), it) }
            ?: emptyList()
        val compiled = FilterCompiler.compile(def.scopeRootId, filter, sort, workspaceId = null, viewer = viewer(), order = o)
        nodeDao.rawNodeQuery(SimpleSQLiteQuery(compiled.sql, compiled.args.toTypedArray()))
    }

    fun allDefs(): Flow<List<SmartListDefEntity>> = dao.all()

    /**
     * Workspaces this rule asks about that the device has not added, named where it can be.
     *
     * The unavoidable cost of a view that spans repos: it can only answer for the ones present, and
     * a partial answer that looks complete is the worst outcome available. Reinstalling and adding
     * back only some of your workspaces is the ordinary way to arrive here, not an edge case — the
     * registry that lists them is device-local, so a fresh install starts with none of them.
     */
    fun absentWorkspaces(def: SmartListDefEntity): List<Filter.InWorkspace> {
        // Whatever is open counts as present even if the caller's list of places has not caught up.
        return parseFilter(def.filterJson).workspacesAbsent(places()).filterNot { ws.isOpen(it.workspaceId) }
    }

    /**
     * The done counterpart of [query]. A rule like "due today AND not done" excludes completed
     * tasks by construction, so a smart list cannot report "n of m done" from its own matches — it
     * has to ask the opposite question too. Null when the rule has no done clause, because then
     * [query] already returns both halves and the done ones can simply be counted.
     */
    fun queryCompleted(def: SmartListDefEntity): Flow<List<NodeEntity>>? {
        val filter = read(def)
        val flipped = completedVariant(filter) ?: return null
        val compiled = FilterCompiler.compile(def.scopeRootId, flipped, emptyList(), workspaceId = null, viewer = viewer(), order = order.value)
        return nodeDao.rawNodeQuery(SimpleSQLiteQuery(compiled.sql, compiled.args.toTypedArray()))
    }

    suspend fun createSmartList(
        title: String,
        scopeRootId: String?,
        filter: Filter,
        sort: List<SortSpec>,
        homeParentId: String?,
        // Personal, explicitly — see Workspaces.personal. A view over repos cannot live inside one
        // of them, and this must not follow a future workspace switcher the way lists will.
    ): String = ws.personal().createSmartList(defFor("", scopeRootId, filter, sort, homeParentId), title)

    suspend fun updateSmartList(
        nodeId: String,
        scopeRootId: String?,
        filter: Filter,
        sort: List<SortSpec>,
        homeParentId: String?,
    ) = ws.writerFor(nodeId).updateSmartList(defFor(nodeId, scopeRootId, filter, sort, homeParentId))

    private fun defFor(
        nodeId: String,
        scopeRootId: String?,
        filter: Filter,
        sort: List<SortSpec>,
        homeParentId: String?,
    ): SmartListDef {
        val applyOnCreate = deriveApplyOnCreate(filter)
        return SmartListDef(
            nodeId = nodeId,
            scopeRootId = scopeRootId,
            filterJson = FilterJson.encodeToString(Filter.serializer(), filter),
            sortJson = FilterJson.encodeToString(ListSerializer(SortSpec.serializer()), sort),
            homeParentId = homeParentId,
            applyOnCreateJson =
                if (applyOnCreate.isEmpty()) null
                else FilterJson.encodeToString(ListSerializer(ApplyOnCreate.serializer()), applyOnCreate),
        )
    }

    /**
     * Write side: the task is added to `home_parent_id`, then the rule's own equality clauses are
     * stamped onto it so it satisfies the filter it was added through.
     */
    suspend fun addTask(def: SmartListDefEntity, title: String): String? {
        val homeId = def.homeParentId ?: def.scopeRootId ?: return null
        val writer = ws.writerFor(homeId)
        val id = writer.addBlock(homeId, NodeType.TASK, title)
        applyOnCreateFor(def.filterJson, def.applyOnCreateJson)
            .filter { it.defId != APPLY_LABEL }
            .forEach { p ->
                // dateRel defers resolution to insert time: a "due today" list stamps the actual
                // today, not the day the rule was written.
                writer.editTask(id) { t ->
                    when (p.defId) {
                        BuiltIns.PRIORITY_DEF_ID -> t.copy(priority = p.text)
                        BuiltIns.ASSIGNEE_DEF_ID -> t.copy(assignee = p.text)
                        BuiltIns.DUE_DEF_ID -> t.copy(
                            due = DueSpec(DueValue.AllDay(java.time.LocalDate.now()))
                        )
                        BuiltIns.DEADLINE_DEF_ID -> t.copy(deadline = java.time.LocalDate.now())
                        else -> t
                    }
                }
            }
        return id
    }
}
