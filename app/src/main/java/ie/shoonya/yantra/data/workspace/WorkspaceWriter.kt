package ie.shoonya.yantra.data.workspace

import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.format.BlockRuns
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.label.LabelRegistry
import ie.shoonya.yantra.data.format.EventRef
import ie.shoonya.yantra.data.format.Block
import ie.shoonya.yantra.data.format.Bullet
import ie.shoonya.yantra.data.format.Heading
import ie.shoonya.yantra.data.format.ImageRef
import ie.shoonya.yantra.data.format.InkRef
import ie.shoonya.yantra.data.format.Numbered
import ie.shoonya.yantra.data.format.PageDoc
import ie.shoonya.yantra.data.format.Prose
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.PageText
import ie.shoonya.yantra.data.format.TaskStatus
import ie.shoonya.yantra.data.format.TaskRef
import ie.shoonya.yantra.data.db.SystemKey
import ie.shoonya.yantra.data.sync.Change
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

/**
 * Every write the app makes, expressed as a change to a file.
 *
 * This is where the inversion actually happens. The repositories used to hand a row to Room and be
 * done; now they hand a transformation to this, which rewrites the page it belongs to and then
 * rebuilds the index from what is on disk. The order is the point — **the file changes first, and
 * Room only ever learns what the files already say.** Nothing can end up in the index that is not in
 * the repo, so nothing can be lost by throwing the index away.
 *
 * Almost every mutation turns out to touch exactly one file: the page holding the line. A task's
 * title, its status, its indent, its position, its due date, its labels — all of those live on the
 * line, so changing any of them rewrites the parent's page and nothing else. Only creating,
 * deleting and re-homing touch two.
 */
class WorkspaceWriter internal constructor(
    private val store: WorkspaceStore,
    /**
     * The index, as the two things a write asks of it — see [IndexPort]. Room in the app; in a unit
     * test, the same answers read straight off the files, which is what lets the write path be
     * exercised on a plain JVM at all.
     */
    private val index: IndexPort,
    private val device: String? = null,
    /**
     * Where a deferred index rebuild runs. Null rebuilds inline after every write, which is what
     * tests want and what any one-shot caller should get.
     */
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
    /**
     * The login to stamp on a task this writer creates — [TaskRef.author]. Asked at each creation
     * rather than captured, because signing in happens after the writer exists. Null writes no
     * token, which is what Personal and a workspace nobody has signed in to both want.
     */
    private val author: () -> String? = { null },
    /**
     * Told about every write that actually happened, so something can decide when files become a
     * commit. Reported here rather than by each repository because a mutation that changed nothing
     * must not count — and this is the only place that knows whether one did.
     */
    private val onChange: (Change) -> Unit = {},
) {
    /** The app's constructor: the index is Room, filled by [indexer]. */
    constructor(
        store: WorkspaceStore,
        db: AppDatabase,
        indexer: Indexer,
        device: String? = null,
        scope: kotlinx.coroutines.CoroutineScope? = null,
        author: () -> String? = { null },
        onChange: (Change) -> Unit = {},
    ) : this(store, RoomIndex(db, indexer), device, scope, author, onChange)

    /** The login this writer stamps with, or null where it stamps nothing — see [author]. */
    fun signedIn(): String? = author()

    /**
     * One writer at a time.
     *
     * Read-modify-write on a whole file has no smaller unit to be atomic at: two coroutines editing
     * different tasks on the same page would each load it, apply their own change, and write it
     * back, and whichever finished second would erase the other. The UI is happy to fire several
     * of these at once — a rename racing an indent change is ordinary.
     */
    private val mutex = Mutex()

    /**
     * Every write, on the IO dispatcher and under the lock.
     *
     * The screens call these from their own scope, which is the main thread, and nothing here ever
     * left it: a tick, an Enter or a delete read and re-parsed the workspace, rebuilt the index and
     * wrote the page with the UI waiting. Switching here rather than at each call site is the
     * difference between a rule and a hope — the same argument `SyncEngine.sync` makes for itself.
     */
    private suspend inline fun <T> locked(crossinline block: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private fun now() = System.currentTimeMillis()

    private fun newId(): String = UUID.randomUUID().toString()

    /** Rebuilds the index from disk. Returns anything the workspace could not resolve. */
    suspend fun reindex(): List<String> = withContext(Dispatchers.IO) { index.rebuild(store) }

    private var pendingIndex: kotlinx.coroutines.Job? = null
    private var indexOwed = false

    /**
     * Brings the index up to date after a write — at once, or after the typing stops.
     *
     * The file is already written by the time this runs; the index is a cache of what the files say,
     * and rebuilding it is by far the most expensive part of a write. Measured on an S24, a workspace
     * of thirty pages spent about 45ms of that per keystroke and one of eighty pages about 135ms,
     * which is a keyboard the app cannot keep up with.
     *
     * So a plain edit defers, exactly as a burst of strokes does and for the same reason: the text
     * being typed is already on screen from the field's own state, nothing else on screen depends on
     * it mid-word, and a deferred rebuild can never be *wrong* — it reads the files, which are always
     * current. The worst it can be is late.
     *
     * A **structural** change never defers. Creating, deleting, completing or moving a block changes
     * what the list contains, and that list is drawn from the index — defer it and the new task does
     * not appear until the timer fires.
     */
    private suspend fun refreshIndex(change: Change) {
        val scope = scope
        if (scope == null || change != Change.EDIT) {
            pendingIndex?.cancel()
            pendingIndex = null
            indexOwed = false
            index.rebuild(store)
            return
        }
        indexOwed = true
        pendingIndex?.cancel()
        pendingIndex = scope.launch {
            delay(INDEX_QUIET_MS)
            // Fresh acquisition: the caller is holding the mutex right now and will release it long
            // before this runs.
            locked {
                if (indexOwed) {
                    index.rebuild(store)
                    indexOwed = false
                }
            }
        }
    }

    /**
     * Rebuilds anything a deferred edit still owes, now.
     *
     * For leaving the app: the files are safe either way, but coming back to an index that is one
     * edit behind would show the old title until something else happened to trigger a rebuild.
     */
    suspend fun flushIndex() {
        pendingIndex?.cancel()
        locked {
            if (indexOwed) {
                index.rebuild(store)
                indexOwed = false
            }
        }
    }

    // ---- pages ----

    /**
     * Loads a page, applies [transform], writes it back, and reindexes.
     *
     * [PageDoc.modifiedAt] is stamped here rather than by callers, so the LWW clock cannot be
     * forgotten by whichever mutation is added next. It is the field the conflict resolver reads,
     * and a page that lies about when it changed loses arbitrations it should win.
     */
    suspend fun editPage(
        pageId: String,
        change: Change = Change.EDIT,
        transform: (PageDoc) -> PageDoc,
    ): Unit = locked {
        val page = loadPage(pageId) ?: return@locked
        val next = transform(page)

        // An edit that changes nothing writes nothing. The UI asks for these constantly — a tap
        // that lands on a row, a rename to the text already there — and honouring them would bump
        // modified_at each time. That is not merely wasteful: modified_at is what the conflict
        // resolver arbitrates on, so a page that keeps claiming to be newer would start winning
        // against real edits made elsewhere, and the sync history would fill with empty diffs.
        if (next.copy(modifiedAt = page.modifiedAt, device = page.device) == page) return@locked

        store.writePage(next.copy(modifiedAt = Instant.ofEpochMilli(now()), device = device))
        refreshIndex(change)
        onChange(change)
    }

    // Through the store's cache rather than straight off disk: every write loads the page it is
    // about, and the rebuild that follows immediately parses the same file again.
    private fun loadPage(pageId: String): PageDoc? = store.readPage(pageId)

    /** A page with no parent: a list, a group, a smart list. Its title lives in its own frontmatter. */
    suspend fun createTopLevel(type: String, title: String?, systemKey: String? = null): String =
        locked {
            val id = newId()
            store.writePage(
                PageDoc(
                    id = id, type = type, parent = null, title = title, systemKey = systemKey,
                    modifiedAt = Instant.ofEpochMilli(now()), device = device, blocks = emptyList(),
                )
            )
            refreshIndex(Change.STRUCTURAL)
            onChange(Change.STRUCTURAL)
            id
        }

    /**
     * Makes sure a task has a page of its own, because it is about to hold something.
     *
     * A task with nothing under it is only a line; giving every one a file would fill the repo with
     * empty documents and make every clone slower for nothing. The file appears the moment there is
     * something to put in it.
     *
     * **Only for a node of this workspace.** The index covers every workspace, so a write that waited
     * out a move finds its task there — in the workspace it went to. Making the page here anyway
     * gave the task a second one, on no page's line and out of anybody's reach.
     *
     * False when there is no page to write on at the end of it, which a caller about to take a line
     * from somewhere else has to know first. That is not the same as there being no file: one that
     * was cut off or edited by hand can lack its `id:` or carry another page's, and what is written
     * to that goes nowhere, or onto the other page. See [ownPage].
     */
    private suspend fun ensurePage(id: String): Boolean {
        if (store.pageFile(id).exists()) return ownPage(id) != null
        val row = index.node(id)?.takeIf { it.workspaceId == store.id } ?: return false
        store.writePage(
            PageDoc(
                id = id, type = row.type, parent = row.parentId,
                // Only a top-level page carries its own title; anything nested is named by its line.
                title = row.title?.takeIf { row.parentId == null },
                systemKey = row.systemKey,
                modifiedAt = Instant.ofEpochMilli(now()), device = device, blocks = emptyList(),
            )
        )
        return ownPage(id) != null
    }

    /**
     * The page [id] names, if its file says it is that page. [WorkspaceStore.writePage] writes to the
     * file the page's own id names, so writing back one that says otherwise would change another.
     */
    private fun ownPage(id: String): PageDoc? = loadPage(id)?.takeIf { it.id == id }

    // ---- blocks on a page ----

    /**
     * Adds a block to [pageId], after [afterId] or at the end.
     *
     * Returns the new block's id. For anything that is not a task the id is positional and will be
     * regenerated by the next reindex — see [PageMapper.blockId] — so it is only good for the call
     * that made it. Empty when there is no such page here — it may have moved to another workspace
     * while this waited its turn — and then nothing was written.
     */
    suspend fun addBlock(
        pageId: String,
        type: String,
        title: String?,
        afterId: String? = null,
        indent: Int = 0,
    ): String = locked {
        val id = if (type == NodeType.TASK || type == NodeType.INK) newId() else ""
        // A task is only a line until it holds something — this is the moment it earns a document.
        // Without this, the first block added to any task went nowhere at all: no page to load, no
        // write, no error, and a screen that looked dead to the touch.
        if (!ensurePage(pageId)) return@locked ""
        val page = loadPage(pageId) ?: return@locked ""
        val block = blockOf(type, id, title.orEmpty(), indent, author = author())
        val at = indexOfBlock(page, afterId)
        val blocks = page.blocks.toMutableList()
        if (afterId != null && at >= 0) blocks.add(at + 1, block) else blocks += block

        store.writePage(page.copy(blocks = blocks, modifiedAt = Instant.ofEpochMilli(now()), device = device))
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        if (id.isNotEmpty()) id else PageMapper.blockId(pageId, blocks.indexOf(block))
    }

    /**
     * Adds an event to [pageId], minting it an id.
     *
     * Separate from [addBlock] because an event cannot be built from a string: it has a span, and
     * [blockOf] has nothing to make one out of. The id is minted rather than positional for the same
     * reason a task's is — an override names its series by id, a reminder is armed against it, and a
     * positional id changes the moment a line is inserted above.
     */
    suspend fun addEvent(pageId: String, event: EventRef, afterId: String? = null): String =
        locked {
            val id = event.id.ifEmpty { newId() }
            if (!ensurePage(pageId)) return@locked ""
            val page = loadPage(pageId) ?: return@locked ""
            val block = event.copy(id = id, raw = null)
            val at = indexOfBlock(page, afterId)
            val blocks = page.blocks.toMutableList()
            if (afterId != null && at >= 0) blocks.add(at + 1, block) else blocks += block

            store.writePage(page.copy(blocks = blocks, modifiedAt = Instant.ofEpochMilli(now()), device = device))
            refreshIndex(Change.STRUCTURAL)
            onChange(Change.STRUCTURAL)
            id
        }

    /** [transform] applied only if the block is an event; other kinds are left alone. */
    suspend fun editEvent(
        nodeId: String,
        change: Change = Change.EDIT,
        transform: (EventRef) -> EventRef,
    ) = editBlock(nodeId, change) { if (it is EventRef) transform(it) else it }

    /** Applies [transform] to whichever block on whichever page carries [nodeId]. */
    suspend fun editBlock(
        nodeId: String,
        change: Change = Change.EDIT,
        transform: (Block) -> Block,
    ) {
        val home = homePageOf(nodeId) ?: return
        editPage(home, change) { page ->
            page.copy(
                blocks = page.blocks.mapIndexed { i, b ->
                    if (blockIdOf(b, page.id, page.blocks, i) == nodeId) transform(b) else b
                }
            )
        }
    }

    /** [transform] applied only if the block is a task line; other kinds are left alone. */
    suspend fun editTask(
        nodeId: String,
        change: Change = Change.EDIT,
        transform: (TaskRef) -> TaskRef,
    ) = editBlock(nodeId, change) { if (it is TaskRef) transform(it) else it }

    /**
     * Moves a block to [toIndex] among its siblings, which is what reordering *is* in this format —
     * and everything indented under it goes with it, see [BlockRuns].
     *
     * [shown], when the caller's [toIndex] was counted among only some of the page's lines — see
     * [BlockRuns.slotAmong]. Answered here, against the file under the lock, and not by the caller
     * against the index: the index is what the screen was drawn from, but the file is what moves.
     *
     * [Change.STRUCTURAL], as [refreshIndex] has always said a move is. It was passed as a plain
     * edit, whose rebuild waits for typing to stop — and for that long the index went on describing
     * the page as it had been. A block the format does not name is known by its line number, so
     * every such id on the page named a different line than it had a moment before, and whatever
     * acted on the ids a screen was still holding acted on the wrong one.
     */
    suspend fun moveBlock(nodeId: String, toIndex: Int, shown: ((Block) -> Boolean)? = null) {
        val home = homePageOf(nodeId) ?: return
        editPage(home, Change.STRUCTURAL) { page ->
            val from = indexOfBlock(page, nodeId)
            if (from < 0) return@editPage page
            val to = if (shown == null) toIndex else BlockRuns.slotAmong(page.blocks, from, toIndex, shown)
            page.copy(blocks = BlockRuns.move(page.blocks, from, to))
        }
    }

    /**
     * Removes a block, and the page and sidecars it owned.
     *
     * The line goes first and the files second, so a crash between the two leaves an orphaned page
     * — which the reconciler reports — rather than a line pointing at nothing, which would render
     * as a task whose page opens empty.
     */
    suspend fun removeBlock(nodeId: String): Unit = withContext(Dispatchers.IO) {
        // A top-level node — a list, a smart list, a group — is not a line on anything. It *is* a
        // page, and its parent is null, which this used to read as "nothing to remove" and return.
        // The effect was that deleting a top-level list did nothing at all: no line to strike out
        // was taken to mean no node to delete. Only lists nested inside a group could be deleted,
        // which is why it looked like it worked at all.
        //
        // deletePage already walks the whole subtree and takes the sidecars with it, so the page is
        // the only thing that has to be named here.
        val home = homePageOf(nodeId)
        if (home == null) {
            locked {
                store.deletePage(nodeId)
                refreshIndex(Change.STRUCTURAL)
                onChange(Change.STRUCTURAL)
            }
            return@withContext
        }

        // Which picture this block owned, resolved while the block still exists. An image block's own
        // id is positional — only tasks and ink blocks carry a generated one — so the file is named
        // by the `ImageRef`'s payload rather than by the node, and deleting `<nodeId>.jpg` would miss
        // it and leave a megabyte in the repo that nothing refers to.
        val picture = loadPage(home)?.blocks
            ?.withIndex()
            ?.firstOrNull { (i, b) -> blockIdOf(b, home, emptyList(), i) == nodeId }
            ?.value
            ?.let { (it as? ImageRef)?.uri }

        editPage(home) { page ->
            page.copy(blocks = page.blocks.filterIndexed { i, b ->
                blockIdOf(b, page.id, page.blocks, i) != nodeId
            })
        }
        locked {
            store.deletePage(nodeId)
            // Both sidecars a block can own. An image left behind is worse than a stray stroke file:
            // it is a megabyte, it is committed, and nothing on any device refers to it again.
            store.inkFile(nodeId).delete()
            picture?.let { store.imageFile(it).delete() }
            refreshIndex(Change.STRUCTURAL)
            onChange(Change.STRUCTURAL)
        }
    }

    /** Re-homes a page: its own frontmatter moves, and so does the line that points at it. */
    /**
     * Takes a line off its page and hands it back — CALENDAR_PLAN.md §28.
     *
     * Half of [reparent], separated because a move to another workspace cannot use the whole of it:
     * the destination page lives in a different store, and one writer only has the one. The node's
     * own files are deliberately left where they are — the caller copies them across first and
     * removes them afterwards, so a failure in the middle leaves two copies rather than none.
     */
    /**
     * The line as it reads, without touching it.
     *
     * Split from [dropLine] so a move can write the copy **before** destroying the original. Taking
     * and returning in one step meant the only copy of a line lived in a local variable between two
     * file writes, and a node that is nothing but a line — which every meeting tapped off a
     * calendar is — had nowhere else to be. See [Workspaces.moveAcross].
     */
    suspend fun peekLine(nodeId: String): Block? = locked {
        val home = homePageOf(nodeId) ?: return@locked null
        val page = loadPage(home) ?: return@locked null
        page.blocks.getOrNull(indexOfBlock(page, nodeId))
    }

    /** Removes the line, once somebody else holds a copy. True when there was one to remove. */
    suspend fun dropLine(nodeId: String): Boolean = locked {
        val home = homePageOf(nodeId) ?: return@locked false
        val page = loadPage(home) ?: return@locked false
        val at = indexOfBlock(page, nodeId)
        if (at < 0) return@locked false
        store.writePage(
            page.copy(
                blocks = page.blocks.filterIndexed { i, _ -> i != at },
                modifiedAt = Instant.ofEpochMilli(now()), device = device,
            )
        )
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        true
    }

    /** Puts a line at the end of a page, and points the page it owns at its new home. */
    /**
     * Writes the line onto a page here. **False when it did not land**, which the caller has to
     * know before removing the original.
     *
     * It used to return nothing and swallow the case: `loadPage(parentId)?.let { … }` quietly did
     * nothing when the destination could not be read, and the caller — having already taken the
     * line out of the source — carried on to delete the files.
     */
    suspend fun putLine(block: Block, parentId: String, nodeId: String): Boolean = locked {
        if (!ensurePage(parentId)) return@locked false
        val target = loadPage(parentId) ?: return@locked false
        store.writePage(
            target.copy(
                blocks = target.blocks + block,
                modifiedAt = Instant.ofEpochMilli(now()), device = device,
            )
        )
        loadPage(nodeId)?.let {
            store.writePage(it.copy(parent = parentId, modifiedAt = Instant.ofEpochMilli(now()), device = device))
        }
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        true
    }

    /** Removes a node's own files, after its line has been taken somewhere else. */
    suspend fun dropFiles(nodeId: String) = locked {
        store.deletePage(nodeId)
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
    }

    // ---- moves to another workspace ----

    /**
     * Runs [block] holding this writer's lock **and** [other]'s, for a write that spans the two.
     *
     * Always taken in one order — by workspace id, then by identity — whichever side asks, so two
     * moves going opposite ways between the same pair queue behind each other instead of each
     * holding one lock and waiting forever on the other. The block must not call anything that
     * takes either lock itself: the mutex is not re-entrant.
     *
     * Both directories' [WorkspaceStore.treeLock]s too, which is what keeps a sync from rewriting
     * the files underneath. Taken after the writers' own, and a sync holds only its one and waits
     * for nobody while it does, so there is no circle to get stuck in.
     */
    private suspend inline fun <T> lockedWith(other: WorkspaceWriter, crossinline block: suspend () -> T): T {
        require(other.store.treeLock !== store.treeLock) { "a move to the same workspace is not a move across" }
        val thisFirst = store.id.compareTo(other.store.id).let {
            if (it != 0) it < 0 else System.identityHashCode(this) <= System.identityHashCode(other)
        }
        val first = if (thisFirst) this else other
        val second = if (thisFirst) other else this
        return withContext(Dispatchers.IO) {
            first.mutex.withLock { second.mutex.withLock {
                first.store.treeLock.withLock { second.store.treeLock.withLock { block() } }
            } }
        }
    }

    /**
     * Why a move across cannot start, or null when it can: both workspaces writable, [targetId] a
     * page [dest] holds or can make (a task there that has never held anything has no file yet), and
     * nothing there already under the names [lines] would arrive with — see [clashAt].
     * Asked **before anything is copied**, because a destination that turns out not to take the
     * lines is how a move used to delete them from here with no copy anywhere.
     */
    private suspend fun refusalToMove(dest: WorkspaceWriter, lines: List<Block>, targetId: String): String? {
        if (store.isAhead) return "workspace '${store.id}' is from a newer build and read-only"
        if (dest.store.isAhead) return "workspace '${dest.store.id}' is from a newer build and read-only"
        if (dest.loadPage(targetId) == null && dest.index.node(targetId)?.workspaceId != dest.store.id) {
            return "${ie.shoonya.yantra.Trace.id(targetId)} is not in workspace '${dest.store.id}'"
        }
        clashAt(dest, lines, targetId)?.let {
            return "workspace '${dest.store.id}' already has a different ${ie.shoonya.yantra.Trace.id(it)}"
        }
        return if (dest.ensurePage(targetId)) null else "could not open ${ie.shoonya.yantra.Trace.id(targetId)}"
    }

    private fun refuse(why: String, tell: (String) -> Unit) {
        ie.shoonya.yantra.Trace.warn("move", "not moved: $why")
        tell(why)
    }

    /**
     * An id [lines] would bring, on them or on any page they own, that [dest] already uses for
     * something else. Null when there is none.
     *
     * Ids are random, so this is one of two things. A move that died half way left a copy there, and
     * it has been edited since: copying over it would lose the edit. Or a shared file here names an
     * id that is somebody's page there, and the line would arrive owning that page. Neither is
     * something to settle by overwriting; the line stays where it is.
     *
     * A copy that still says the same is not a clash, so asking again finishes the move that died.
     *
     * A picture counts only if the file differs ([WorkspaceStore.holdsAnother]): two lines may show
     * the same one, and neither owns the other.
     */
    private fun clashAt(dest: WorkspaceWriter, lines: List<Block>, targetId: String): String? {
        val files = lines.mapNotNull { fileKeyOf(it) }.flatMap { store.subtreeFiles(it) }.distinct()
        files.firstOrNull { dest.store.holdsAnother(it) }?.let { return it.nameWithoutExtension }

        val coming = files.mapTo(HashSet()) { it.name }
        val pages = files.filter { it.extension == "md" }.mapNotNull { f ->
            store.readPage(f.nameWithoutExtension)?.also {
                // A file that says it is some other page would be that page there.
                if (it.id.isNotEmpty() && it.id != f.nameWithoutExtension) return it.id
            }
        }
        val carried = lines + pages.flatMap { it.blocks }
        val keys = carried.mapNotNullTo(HashSet()) { identityOf(it) }
        keys.firstOrNull { key ->
            listOf(dest.store.pageFile(key), dest.store.inkFile(key), dest.store.imageFile(key))
                .any { it.exists() && it.name !in coming }
        }?.let { return it }

        val arriving = lines.mapNotNullTo(HashSet()) { asArrived(it) }
        dest.store.readPages().filter { "${it.id}.md" !in coming }.forEach { page ->
            page.blocks.forEach { b ->
                val key = identityOf(b)
                if (key != null && key in keys && !(page.id == targetId && asArrived(b) in arriving)) return key
            }
        }
        return null
    }

    /** The id a line carries, for the kinds that have one of their own. */
    private fun identityOf(line: Block): String? = if (line is ImageRef) null else fileKeyOf(line)

    /** A line that has an id, as it reads flush left — to tell the same line from another with its id. */
    private fun asArrived(line: Block): String? =
        identityOf(line)?.let { PageCodec.encodeBlock(withIndent(line, 0)) }

    /**
     * [page]'s lines with [lines] at the end, **less whatever a move that died half way put there**.
     *
     * Decided a run at a time, a run being a line and what is indented under it, because only its
     * head can be relied on to have an id. If the head is on the page already, what is under it here
     * is matched against what is under it there: a note or a picture that arrived with it is not
     * added again, and one put under it since goes in after the rest rather than being left out —
     * everything in [lines] is about to be struck where it came from.
     */
    private fun withArrivals(page: PageDoc, lines: List<Block>): List<Block> {
        val out = page.blocks.toMutableList()
        fun there() = out.mapNotNullTo(HashSet()) { asArrived(it) }
        var i = 0
        while (i < lines.size) {
            val run = lines.subList(i, BlockRuns.end(lines, i))
            i += run.size
            val had = there()
            val head = asArrived(run[0])
            val at = if (head == null) -1 else out.indexOfFirst { asArrived(it) == head }
            if (at < 0) {
                out += run.filter { asArrived(it).let { said -> said == null || said !in had } }
                continue
            }
            val end = BlockRuns.end(out, at)
            val shift = out[at].indent - run[0].indent
            fun said(b: Block, by: Int) = PageCodec.encodeBlock(withIndent(b, b.indent + by))
            val under = out.subList(at, end).mapTo(ArrayList()) { said(it, 0) }
            // `remove` takes one each time, so a line said twice here and once there is added once.
            val missing = run.filterNot { under.remove(said(it, shift)) || asArrived(it).let { id -> id != null && id in had } }
            out.addAll(end, missing.map { withIndent(it, it.indent + shift) })
        }
        return out
    }

    /**
     * Copies what [lines] own into [dest], and takes every copy back if anything after it throws
     * before the originals are touched. Returns what [write] returned.
     */
    private suspend fun <T> copyingTo(dest: WorkspaceWriter, lines: List<Block>, targetId: String, write: suspend () -> T): T {
        val copied = ArrayList<java.io.File>()
        val targetBefore = dest.loadPage(targetId)
        try {
            lines.forEach { line -> fileKeyOf(line)?.let { dest.store.adopt(store, it, copied) } }
            return write()
        } catch (t: Throwable) {
            dest.store.discard(copied)
            // Only if the line got there, and never instead of saying what went wrong first.
            runCatching { targetBefore?.takeIf { it != dest.loadPage(targetId) }?.let { dest.store.writePage(it) } }
                .onFailure { t.addSuppressed(it) }
            throw t
        }
    }

    /**
     * The second half of a move, once [dest] has its copies: [remove] takes the originals away, and
     * then both indexes are rebuilt and both workspaces reported as changed, **whatever happens**.
     *
     * The files have moved by then. A caller that went away — the screen was left during a rebuild,
     * which is a suspension point — or an index that would not rebuild used to skip what was left,
     * so the task went on showing where it had been and neither side had anything to commit.
     */
    private suspend fun finishMove(dest: WorkspaceWriter, remove: () -> Unit) = withContext(NonCancellable) {
        try {
            remove()
        } finally {
            listOf(dest, this@WorkspaceWriter).forEach { w ->
                try {
                    w.refreshIndex(Change.STRUCTURAL)
                } catch (e: Exception) {
                    w.indexOwed = true      // so leaving the app tries again — see [flushIndex]
                    ie.shoonya.yantra.Trace.error("move", "moved, but workspace '${w.store.id}' could not be indexed", e)
                }
                w.onChange(Change.STRUCTURAL)
            }
        }
    }

    /**
     * Moves one line, and the page and sidecars it owns, onto [newParent] in [dest]'s workspace —
     * CALENDAR_PLAN.md §28, the one-node move behind [Workspaces.moveAcross]. True when it moved.
     *
     * **Both workspaces stay locked from the first read to the last removal.** This used to be
     * four calls — copy the files, read the line, put it there, take it from here — each taking
     * and releasing its own lock, so a widget writing into the task's page in between had its line
     * copied nowhere and then deleted with the page. A sync rewriting the files is kept out as
     * well, by a lock of its own — see [lockedWith]. The order inside is unchanged and still the
     * point: written there before it is taken from here, so being killed part-way leaves two
     * copies rather than none, and a copy that throws is taken back.
     *
     * [onRefused] is told why, when nothing moved. [afterCopy] is for tests: the moment between the
     * two halves, with both locks held.
     */
    internal suspend fun moveLineTo(
        dest: WorkspaceWriter, nodeId: String, newParent: String,
        onRefused: (String) -> Unit = {}, afterCopy: suspend () -> Unit = {},
    ): Boolean = lockedWith(dest) {
        val home = homeHere(nodeId)
        val page = home?.let { loadPage(it) }
        val at = page?.let { indexOfBlock(it, nodeId) } ?: -1
        val refused = if (page == null || at < 0) null else refusalToMove(dest, listOf(page.blocks[at]), newParent)
        when {
            page == null || at < 0 -> false.also { refuse("no line for ${ie.shoonya.yantra.Trace.id(nodeId)}", onRefused) }
            refused != null -> false.also { refuse(refused, onRefused) }
            else -> {
                val line = page.blocks[at]
                copyingTo(dest, listOf(line), newParent) {
                    val stamp = Instant.ofEpochMilli(now())
                    val target = dest.loadPage(newParent)!!
                    dest.store.writePage(target.copy(blocks = withArrivals(target, listOf(line)), modifiedAt = stamp, device = dest.device))
                    dest.ownPage(nodeId)?.let {
                        dest.store.writePage(it.copy(parent = newParent, modifiedAt = stamp, device = dest.device))
                    }
                }
                afterCopy()
                finishMove(dest) {
                    // Read again under the same lock: nothing can have moved it, but the page the line
                    // owned may share the cache with this one.
                    loadPage(page.id)?.let { fresh ->
                        store.writePage(
                            fresh.copy(blocks = fresh.blocks.filterIndexed { i, _ -> i != at }, modifiedAt = Instant.ofEpochMilli(now()), device = device)
                        )
                    }
                    store.deletePage(nodeId)
                }
                true
            }
        }
    }

    /**
     * Moves several lines, each with what is indented under it, to the end of [targetId] in
     * [dest]'s workspace: [moveLines] across two workspaces, behind [Workspaces.moveNodes].
     * Returns how many of [nodeIds] moved.
     *
     * **Both workspaces stay locked from the first read to the last removal**, for the reason
     * [moveLineTo] gives and one more: this used to read the lines, copy them, and then *pick them
     * again* to remove them. A subtask added under a picked line in between was struck with no
     * copy anywhere, and a line known only by its number (`page~3`) could be a different line by
     * then — so the one removed was not the one copied. Now what is removed is exactly what was
     * read, at the positions it was read from, and nothing can write here in between.
     *
     * The target is checked before anything is copied; files go first, then the lines, then the
     * originals, and the copies are taken back if anything throws before the originals go.
     *
     * [onRefused] is told why, when nothing moved. [afterCopy] is for tests: the moment between the
     * two halves, with both locks held.
     */
    internal suspend fun moveLinesTo(
        dest: WorkspaceWriter, nodeIds: List<String>, targetId: String,
        onRefused: (String) -> Unit = {}, afterCopy: suspend () -> Unit = {},
    ): Int = lockedWith(dest) {
        val picked = pick(nodeIds, null)
        val lines = picked.flatMap { it.lines }
        val refused = if (picked.isEmpty()) null else refusalToMove(dest, lines, targetId)
        when {
            picked.isEmpty() -> 0
            refused != null -> 0.also { refuse(refused, onRefused) }
            else -> {
                copyingTo(dest, lines, targetId) {
                    // Thrown rather than returned, so that the copies are taken back.
                    check(dest.appendLines(lines, targetId) { withArrivals(it, lines) }) { "no page to put the lines on" }
                }
                afterCopy()
                finishMove(dest) {
                    picked.forEach { strike(it) }
                    lines.forEach { b ->
                        when (b) {
                            is TaskRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                            is EventRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                            is InkRef -> store.deletePage(b.id)
                            is ImageRef -> store.imageFile(b.uri).delete()
                            else -> Unit
                        }
                    }
                }
                picked.sumOf { it.heads }
            }
        }
    }

    /**
     * What a line's files are named after, if it can own any: a task's or an event's page tree, a
     * drawing's strokes, a picture. The key [WorkspaceStore.adopt] is asked for.
     */
    private fun fileKeyOf(line: Block): String? = when (line) {
        is TaskRef -> line.id.takeIf { it.isNotEmpty() }
        is EventRef -> line.id.takeIf { it.isNotEmpty() }
        is InkRef -> line.id
        is ImageRef -> line.uri
        else -> null
    }

    // ---- several lines at once ----

    /**
     * Moves several lines to the end of another page of this workspace, as one thing.
     *
     * For "these twenty tasks should have been a list of their own". Doing that with [reparent]
     * twenty times is twenty writes of the page they are leaving, twenty of the page they are
     * going to, twenty index rebuilds and twenty commits — and a failure at the ninth leaves the
     * job half done with nothing to say which half.
     *
     * **Each line takes what is indented under it** ([BlockRuns.end]), which [reparent] does not:
     * nesting on a page is indentation and nothing else, so a parent that leaves without its
     * subtasks has not been moved, it has been taken apart. A line that is asked for and is
     * already travelling under another is not moved twice.
     *
     * **They arrive in the order they were in.** Lines from one page keep that page's order,
     * whatever order they were ticked in; if they come from several pages, the pages follow one
     * another in the order [nodeIds] first names them. Each run is set flush left — the line it was
     * indented under may not have come — and keeps its own shape below that.
     *
     * **Every file is written once**: the destination, then the pages the moved lines own (their
     * `parent`), then each page that lost lines. In that order so that being killed part-way
     * leaves a line in two places rather than in none; a duplicate can be deleted, and a task that
     * is on no page cannot be found to be put back. One index rebuild and one commit at the end.
     *
     * Lines already on [targetId] stay where they are, and so does anything [targetId] is itself
     * inside — a page cannot be moved into its own contents. Returns how many lines were asked
     * for and moved, not counting what travelled under them.
     */
    suspend fun moveLines(nodeIds: List<String>, targetId: String): Int = locked {
        val picked = pick(nodeIds, targetId)
        // Before anything is struck, and only then: a target that has left this workspace, or whose
        // file does not read as its page, has nowhere to put them.
        if (picked.isEmpty() || !appendLines(picked.flatMap { it.lines }, targetId)) return@locked 0
        picked.forEach { strike(it) }
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        picked.sumOf { it.heads }
    }

    /**
     * What [moveLines] would carry, without carrying it. The first half of a move to another
     * workspace, which has to copy files across between reading the lines and removing them.
     */
    suspend fun peekLines(nodeIds: List<String>, targetId: String? = null): List<Block> =
        locked { pick(nodeIds, targetId).flatMap { it.lines } }

    /** Puts [blocks] at the end of [parentId] in one write. The receiving half of a move across. */
    suspend fun putLines(blocks: List<Block>, parentId: String) = locked {
        if (blocks.isEmpty()) return@locked
        appendLines(blocks, parentId)
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
    }

    /**
     * Takes the lines [peekLines] reported off their pages, and removes the files they own — after
     * the other workspace has its copies. One write per page that loses a line.
     */
    suspend fun dropLines(nodeIds: List<String>): Int = locked {
        val picked = pick(nodeIds, null)
        if (picked.isEmpty()) return@locked 0
        picked.forEach { strike(it) }
        picked.flatMap { it.lines }.forEach { b ->
            when (b) {
                is TaskRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                is EventRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                is InkRef -> store.deletePage(b.id)
                is ImageRef -> if (!store.isAhead) store.imageFile(b.uri).delete()
                else -> Unit
            }
        }
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        picked.sumOf { it.heads }
    }

    /**
     * Deletes several lines, and the files each one owns, as one thing — a selection's Delete.
     *
     * **Only the lines asked for**, as deleting one line has always been ([removeBlock]): indenting
     * is layout, so what sat indented under a deleted line is still somebody's line and stays,
     * brought back to a legal depth in the same write rather than in a second one. A task's own
     * page goes with it, and with that everything on the page — that *is* the task.
     *
     * **Every id is resolved against its page before anything changes.** A block the format does
     * not name is known by its line number, so deleting one at a time would renumber the rest of
     * the selection under its feet and the second delete would take the wrong line. Each page is
     * read once, the doomed lines found by position, and the page written once; then one index
     * rebuild and one change for sync to commit, however many went.
     *
     * Returns how many lines were removed.
     */
    suspend fun removeLines(nodeIds: List<String>): Int = locked {
        val stamp = Instant.ofEpochMilli(now())
        var removed = 0
        byHomePage(nodeIds).forEach { (home, ids) ->
            val page = loadPage(home) ?: return@forEach
            val at = ids.map { indexOfBlock(page, it) }.filter { it >= 0 }.toSortedSet()
            if (at.isEmpty()) return@forEach
            val gone = at.map { page.blocks[it] }
            val kept = normalized(page.blocks.filterIndexed { i, _ -> i !in at })
            store.writePage(page.copy(blocks = kept, modifiedAt = stamp, device = device))
            // The files second, as [removeBlock] orders it: a crash between leaves an orphaned page
            // the reconciler reports, never a line pointing at nothing.
            gone.forEach { b ->
                when (b) {
                    is TaskRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                    is EventRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                    is InkRef -> store.deletePage(b.id)
                    is ImageRef -> if (!store.isAhead) store.imageFile(b.uri).delete()
                    else -> Unit
                }
            }
            removed += at.size
        }
        if (removed > 0) {
            refreshIndex(Change.STRUCTURAL)
            onChange(Change.STRUCTURAL)
        }
        removed
    }

    /**
     * Ticks every open task among [nodeIds], one write per page — a selection's Done.
     *
     * Exactly what [ie.shoonya.yantra.data.repo.NodeRepository.setDone] writes for one: done,
     * stamped with today, and nobody left on it. Anything that is not a task, or is already done,
     * is passed over rather than restamped — a task finished last week was not finished today.
     * Returns how many were ticked.
     */
    suspend fun completeTasks(nodeIds: List<String>, today: java.time.LocalDate = java.time.LocalDate.now()): Int =
        locked {
            val stamp = Instant.ofEpochMilli(now())
            var ticked = 0
            byHomePage(nodeIds).forEach { (home, ids) ->
                val page = loadPage(home) ?: return@forEach
                val at = ids.map { indexOfBlock(page, it) }.filter { it >= 0 }.toSet()
                var here = 0
                val blocks = page.blocks.mapIndexed { i, b ->
                    if (i !in at || b !is TaskRef || b.status == TaskStatus.DONE) b
                    else {
                        here++
                        b.copy(status = TaskStatus.DONE, doneAt = today, startedBy = emptyList())
                    }
                }
                if (here == 0) return@forEach
                store.writePage(page.copy(blocks = blocks, modifiedAt = stamp, device = device))
                ticked += here
            }
            if (ticked > 0) {
                refreshIndex(Change.STRUCTURAL)
                onChange(Change.STRUCTURAL)
            }
            ticked
        }

    /**
     * Several lines as markdown, for the clipboard — a selection's Copy. Writes nothing.
     *
     * Through the format's own serializer ([PageCodec.encodeLines]), in page order, so pasting into
     * a note gives back the text the file holds: `- [ ] Call Bob due:2026-12-21`, `# Heading`,
     * numbered items counted afresh. Each page's lines are set flush left against the shallowest
     * of them and keep their shape below that.
     *
     * **Copied as text, not as identities.** A task's `^id`, its author and its calendar link are
     * left off: pasted back onto a page the line would otherwise claim to *be* the original — two
     * lines, one id, and every edit to either landing on whichever the index found first. Sketches
     * and pictures are left out entirely: their line is only a reference to a file, and two lines
     * naming one file means deleting either deletes the picture under the other.
     */
    suspend fun copyLines(nodeIds: List<String>): String = locked {
        buildString {
            byHomePage(nodeIds).forEach { (home, ids) ->
                val page = loadPage(home) ?: return@forEach
                val chosen = ids.map { indexOfBlock(page, it) }.filter { it >= 0 }.distinct().sorted()
                    .map { page.blocks[it] }
                append(forClipboard(chosen))
            }
        }.trimEnd('\n')
    }

    /**
     * Lines as the clipboard gets them: flush left against the shallowest, without identities, and
     * without sketches and pictures — see [copyLines] for why each.
     */
    private fun forClipboard(chosen: List<Block>): String {
        val kept = chosen.filter { it !is InkRef && it !is ImageRef }
        if (kept.isEmpty()) return ""
        val base = kept.minOf { it.indent }
        val lines = kept.map { b ->
            when (val c = withIndent(b, b.indent - base)) {
                is TaskRef -> c.copy(id = "", author = null, external = null, raw = null)
                is EventRef -> c.copy(id = "", author = null, external = null, forTaskId = null, raw = null)
                else -> c
            }
        }
        return PageCodec.encodeLines(lines)
    }

    // ---- text selected across blocks ----

    /** What [editTextRange] does to the words a page selection covers. */
    enum class RangeEdit { DELETE, HIGHLIGHT, UNDERLINE }

    /**
     * Words selected across blocks of one page, as markdown — the text selection's Copy. From
     * [startOffset] in [startId] to [endOffset] in [endId], offsets into the stored text; see
     * [PageText.copy] for how a partial block reads.
     */
    suspend fun copyTextRange(startId: String, startOffset: Int, endId: String, endOffset: Int): String = locked {
        val (page, from, to) = resolveRange(startId, startOffset, endId, endOffset) ?: return@locked ""
        forClipboard(PageText.copy(page.blocks, from, to)).trimEnd('\n')
    }

    /**
     * Deletes, highlights or underlines words selected across blocks of one page — in one write.
     *
     * Both ends are resolved against the file under the lock, so positional ids name the lines the
     * screen meant. A delete takes the files of whatever it removes whole, exactly as
     * [removeLines] does, and leaves the indentation legal. True when the page changed.
     */
    suspend fun editTextRange(
        startId: String, startOffset: Int, endId: String, endOffset: Int, edit: RangeEdit,
    ): Boolean = locked {
        val (page, from, to) = resolveRange(startId, startOffset, endId, endOffset) ?: return@locked false
        var removed: List<Block> = emptyList()
        val next = when (edit) {
            RangeEdit.DELETE -> PageText.delete(page.blocks, from, to).also { removed = it.removed }.blocks
            RangeEdit.HIGHLIGHT -> PageText.mark(page.blocks, from, to, ie.shoonya.yantra.data.format.Markdown.Kind.HIGHLIGHT)
            RangeEdit.UNDERLINE -> PageText.mark(page.blocks, from, to, ie.shoonya.yantra.data.format.Markdown.Kind.UNDERLINE)
        }.let(::normalized)
        if (next == page.blocks) return@locked false
        store.writePage(page.copy(blocks = next, modifiedAt = Instant.ofEpochMilli(now()), device = device))
        removed.forEach { b ->
            when (b) {
                is TaskRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                is EventRef -> if (b.id.isNotEmpty()) store.deletePage(b.id)
                is InkRef -> store.deletePage(b.id)
                is ImageRef -> if (!store.isAhead) store.imageFile(b.uri).delete()
                else -> Unit
            }
        }
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        true
    }

    /** Both ends of a range on the one page they must share, or null. */
    private suspend fun resolveRange(
        startId: String, startOffset: Int, endId: String, endOffset: Int,
    ): Triple<PageDoc, PageText.Point, PageText.Point>? {
        val home = homePageOf(startId) ?: return null
        if (homePageOf(endId) != home) return null
        val page = loadPage(home) ?: return null
        val i = indexOfBlock(page, startId)
        val j = indexOfBlock(page, endId)
        if (i < 0 || j < 0) return null
        return Triple(page, PageText.Point(i, startOffset), PageText.Point(j, endOffset))
    }

    /** [nodeIds] grouped by the page whose lines they are, in the order the pages are first named. */
    private suspend fun byHomePage(nodeIds: List<String>): Map<String, List<String>> {
        val byPage = LinkedHashMap<String, MutableList<String>>()
        nodeIds.distinct().forEach { id ->
            val home = homePageOf(id) ?: return@forEach
            byPage.getOrPut(home) { ArrayList() } += id
        }
        return byPage
    }

    /** The lines leaving one page: where they are on it, and what they look like set flush left. */
    private class Leaving(val page: PageDoc, val at: Set<Int>, val lines: List<Block>, val heads: Int)

    private suspend fun pick(nodeIds: List<String>, targetId: String?): List<Leaving> {
        // A page cannot go inside itself: the destination, and everything it sits within, stays.
        val pinned = HashSet<String>()
        var up = targetId
        while (up != null && pinned.add(up)) up = index.node(up)?.parentId

        val byPage = LinkedHashMap<String, MutableList<String>>()
        nodeIds.distinct().forEach { id ->
            if (id in pinned) return@forEach
            val home = homeHere(id) ?: return@forEach
            if (home != targetId) byPage.getOrPut(home) { ArrayList() } += id
        }
        return byPage.mapNotNull { (home, ids) ->
            val page = loadPage(home) ?: return@mapNotNull null
            val at = java.util.TreeSet<Int>()
            val lines = ArrayList<Block>()
            var heads = 0
            // In the page's order, so a line already inside a run that is going is seen as such.
            ids.map { indexOfBlock(page, it) }.filter { it >= 0 }.sorted().forEach { from ->
                heads++
                if (from in at) return@forEach
                val base = page.blocks[from].indent
                for (i in from until BlockRuns.end(page.blocks, from)) {
                    at += i
                    lines += withIndent(page.blocks[i], page.blocks[i].indent - base)
                }
            }
            if (at.isEmpty()) null else Leaving(page, at, lines, heads)
        }
    }

    /**
     * Puts [blocks] at the end of [parentId], or where [placed] says, and points the page of every
     * one of them at it. **False when there is no page to put them on**, and then nothing was written:
     * a caller that is moving them must not take them from where they are.
     */
    private suspend fun appendLines(
        blocks: List<Block>, parentId: String, placed: (PageDoc) -> List<Block> = { it.blocks + blocks },
    ): Boolean {
        // The new home may be a task that has never held anything and so has no file yet.
        if (!ensurePage(parentId)) return false
        val page = ownPage(parentId) ?: return false
        val stamp = Instant.ofEpochMilli(now())
        store.writePage(page.copy(blocks = placed(page), modifiedAt = stamp, device = device))
        blocks.forEach { b ->
            val id = (b as? TaskRef)?.id ?: (b as? EventRef)?.id ?: return@forEach
            if (id.isEmpty()) return@forEach
            ownPage(id)?.let { store.writePage(it.copy(parent = parentId, modifiedAt = stamp, device = device)) }
        }
        return true
    }

    private fun strike(leaving: Leaving) {
        // Read again rather than written from what was read before: the pages the lines own have
        // been written since, and one of them may be this very page's neighbour in the cache.
        val page = loadPage(leaving.page.id) ?: return
        store.writePage(
            page.copy(
                blocks = page.blocks.filterIndexed { i, _ -> i !in leaving.at },
                modifiedAt = Instant.ofEpochMilli(now()), device = device,
            )
        )
    }

    suspend fun reparent(nodeId: String, newParent: String?) = locked {
        // The new home may be a task that has never held anything and so has no file yet — or one that
        // is not in this workspace any more, and then the line stays where it is.
        if (newParent != null && !ensurePage(newParent)) {
            return@locked ie.shoonya.yantra.Trace.warn("move", "not moved: no page for ${ie.shoonya.yantra.Trace.id(newParent)} in workspace '${store.id}'")
        }
        val old = homePageOf(nodeId)
        val page = ownPage(nodeId)
        val at = old?.let { loadPage(it) }?.let { indexOfBlock(it, nodeId) } ?: -1

        // Written there before it is taken from here, as every other move is: a write that throws in
        // between leaves the line twice rather than nowhere. At the end, so that on the page it is
        // already on it is still at [at].
        if (newParent != null) {
            val moved = old?.let { loadPage(it) }?.blocks?.getOrNull(at) ?: TaskRef(id = nodeId, title = "")
            loadPage(newParent)?.let { p ->
                store.writePage(
                    p.copy(blocks = p.blocks + moved, modifiedAt = Instant.ofEpochMilli(now()), device = device)
                )
            }
        }
        if (at >= 0) loadPage(old!!)?.let { p ->
            store.writePage(
                p.copy(
                    blocks = p.blocks.filterIndexed { i, _ -> i != at },
                    modifiedAt = Instant.ofEpochMilli(now()), device = device,
                )
            )
        }
        page?.let {
            store.writePage(it.copy(parent = newParent, modifiedAt = Instant.ofEpochMilli(now()), device = device))
        }
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
    }

    // ---- structure ----

    /**
     * The one rule indentation obeys: the first line of a run sits flush left, and no line is more
     * than one step deeper than the line above it. Anything else cannot be read as structure.
     *
     * Indent is stored rather than derived, so it does not stay true on its own — deleting the line
     * above one, or dragging a block to the top, can leave an indent with nothing to be indented
     * under. Every operation that changes a run ends here.
     */
    suspend fun normalizeIndents(pageId: String) = editPage(pageId) { page ->
        page.copy(blocks = normalized(page.blocks))
    }

    /** [normalizeIndents]'s rule, on lines in hand — for a write that has to apply it itself. */
    private fun normalized(blocks: List<Block>): List<Block> {
        var ceiling = 0
        return blocks.map { b ->
            val fixed = b.indent.coerceIn(0, ceiling)
            ceiling = fixed + 1
            if (fixed == b.indent) b else withIndent(b, fixed)
        }
    }

    /**
     * Changes a block's kind, keeping its text and depth.
     *
     * Refuses to convert a task that owns a page: its id lives in the `^…` marker and nothing else
     * carries one, so becoming a paragraph would leave the page with no line pointing at it and
     * everything on it unreachable. Better to decline than to strand it.
     */
    suspend fun convertBlock(nodeId: String, type: String): String = withContext(Dispatchers.IO) {
        if (type != NodeType.TASK && store.pageFile(nodeId).exists()) {
            if (loadPage(nodeId)?.blocks?.isNotEmpty() == true) return@withContext nodeId
            store.deletePage(nodeId)
        }
        // A task line owns a real id, and a converted line has to be given one.
        //
        // This used to reuse `nodeId`, which for anything but a task is the *derived* id — page id
        // plus line number (see PageMapper.blockId). Turning a paragraph into a task therefore wrote
        // a positional id into the file as though it were a name: `^<page>~3`. It stopped meaning
        // the same line as soon as anything above it moved, and dropping it into a route resolved
        // straight back to the page it names — so tapping the task you had just made opened the page
        // you made it on. Minting one here is the only moment the block acquires an identity, and
        // the id is returned so the caller can follow the caret to it.
        val minted = if (type == NodeType.TASK || type == NodeType.INK) newId() else nodeId
        var settled = nodeId
        // Structural when the line is about to be known by a different id: until the index has been
        // rebuilt the screen is holding a row whose id no longer names anything on the page, and
        // every keystroke sent to it is dropped without a word.
        editBlock(nodeId, if (minted != nodeId) Change.STRUCTURAL else Change.EDIT) { b ->
            val text = when (b) {
                is TaskRef -> b.title
                is Heading -> b.text
                is Bullet -> b.text
                is Numbered -> b.text
                is Prose -> b.text
                is ImageRef -> b.uri
                is EventRef -> b.title
                is InkRef -> ""
            }
            // A task that already has an identity keeps it: converting a task to a task is a no-op,
            // and converting away and back should not fork its page.
            val id = if (b is TaskRef && b.id.isNotEmpty()) b.id else minted
            settled = id
            // Who added it does not change because its kind did. A line that was already a task
            // keeps its author; one that becomes a task now is being added now, by whoever did it.
            blockOf(type, id, text, b.indent, author = if (b is TaskRef) b.author else author())
        }
        settled
    }

    private fun withIndent(b: Block, indent: Int): Block = when (b) {
        is TaskRef -> b.copy(indent = indent)
        is Heading -> b.copy(indent = indent)
        is Bullet -> b.copy(indent = indent)
        is Numbered -> b.copy(indent = indent)
        is Prose -> b.copy(indent = indent)
        is InkRef -> b.copy(indent = indent)
        is ImageRef -> b.copy(indent = indent)
        is EventRef -> b.copy(indent = indent)
    }

    /**
     * Claims a stable identity for a page — `today`, `inbox`.
     *
     * Writes the file, not the row: the key is frontmatter, so stamping it only in the index would
     * hold until the next reindex and then quietly come undone, which is exactly the sort of bug
     * that looks like the app forgetting things at random.
     */
    suspend fun setSystemKey(pageId: String, key: String) =
        editPage(pageId) { it.copy(systemKey = key) }

    // ---- registries ----

    /** A smart list is a page with no blocks; its rule lives beside it in the workspace meta. */
    suspend fun createSmartList(def: SmartListDef, title: String, systemKey: String? = null): String =
        locked {
            val id = def.nodeId.ifEmpty { newId() }
            store.writePage(
                PageDoc(
                    id = id, type = NodeType.SMART_LIST, parent = null, title = title,
                    systemKey = systemKey, modifiedAt = Instant.ofEpochMilli(now()),
                    device = device, blocks = emptyList(),
                )
            )
            store.writeSmartList(def.copy(nodeId = id))
            refreshIndex(Change.STRUCTURAL)
            onChange(Change.STRUCTURAL)
            id
        }

    suspend fun updateSmartList(def: SmartListDef) = locked {
        store.writeSmartList(def)
        // Not deferred despite being an edit: changing a rule changes which tasks a list contains,
        // and that list is drawn from the index.
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.EDIT)
    }

    /**
     * Removes a label from the workspace, and the tag from every line carrying it.
     *
     * **Both halves, or it comes back.** A label has two homes: `meta/labels.json`, which is where
     * one created from the picker is written, and the `#tag` on each line that uses it, from which
     * the reconciler derives any label the registry does not already know. Forgetting the registry
     * leaves a label nothing uses; forgetting the lines leaves a label that is re-derived on the
     * very next reindex and appears to have survived being deleted.
     *
     * Returns how many lines were changed, so the caller can say what it did rather than guess.
     *
     * Structural: a chip vanishing from tasks on screen is exactly the kind of change a deferred
     * reindex would leave half-applied and looking broken.
     */
    suspend fun deleteLabel(name: String): Int = locked {
        val matches = { it: String -> LabelCanon.key(it) == LabelCanon.key(name) }
        store.writeLabels(store.readLabels().filterNot { matches(it.name) })

        var stripped = 0
        store.readPages().forEach { page ->
            var touched = false
            val blocks = page.blocks.map { block ->
                if (block !is TaskRef || block.labels.none(matches)) block
                else {
                    touched = true
                    stripped++
                    // `raw = null` so the line is written from the block rather than from the bytes
                    // it was read as — those bytes still hold the tag being removed.
                    block.copy(labels = block.labels.filterNot(matches), raw = null)
                }
            }
            if (touched) {
                store.writePage(
                    page.copy(blocks = blocks, modifiedAt = Instant.ofEpochMilli(now()), device = device)
                )
            }
        }
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.STRUCTURAL)
        stripped
    }

    /** The label registry is the workspace's, so a tag typed on one device is the same on another. */
    suspend fun upsertLabel(label: LabelDef) = locked {
        // By name as well as by id. One workspace cannot hold two definitions of one tag — the
        // index keys them by name and would drop one anyway — and a registry that carries both has
        // no way to say which colour it means. Files written before `LabelRepository.setColor`
        // learned to write to the workspace that owns the label have exactly that shape, so they
        // are tidied the first time anything here writes rather than being left to keep losing the
        // argument differently on each rebuild.
        //
        // In place, and under this workspace's id for the name whatever id the caller brought: a
        // recolour used to move the entry to the end of the file, and to keep a foreign id if it
        // was handed one.
        val key = LabelCanon.key(label.name)
        val mine = label.copy(id = WorkspaceReconciler.idFor(store.id, key))
        val had = LabelRegistry.merged(store.id, store.readLabels())
        val at = had.indexOfFirst { LabelCanon.key(it.name) == key }
        // The spelling stays the one the tag was first written with; only the colour is news.
        store.writeLabels(
            if (at < 0) had + mine
            else had.toMutableList().also { it[at] = mine.copy(name = had[at].name) }
        )
        // A renamed or recoloured label is visible on every chip carrying it; deferring would leave
        // the old colour on screen for no reason anyone could see.
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.EDIT)
    }

    /**
     * The workspace's label called [name], made if there is none.
     *
     * **Asked of the file, under the lock**, which is the only place the answer is certain. The
     * repository asks the index first, and the index is a moment behind any write that has not
     * been rebuilt yet: two tags made in quick succession, or one made on a registry the index
     * has not caught up with, were each "not there yet" and each written. A name that is already
     * in the registry comes back as it is — its spelling, its colour — and [color] is ignored,
     * because making a label that exists is not a request to repaint it.
     */
    suspend fun labelNamed(name: String, color: Long?): LabelDef = locked {
        val had = LabelRegistry.merged(store.id, store.readLabels())
        LabelRegistry.find(had, name)?.let { return@locked it }
        val made = LabelDef(WorkspaceReconciler.idFor(store.id, LabelCanon.key(name)), name.trim(), color)
        store.writeLabels(had + made)
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.EDIT)
        made
    }

    /** One line, appended. Never rewritten — that is what keeps two offline devices from colliding. */
    suspend fun appendFocus(line: String, month: String) = locked {
        store.appendFocus(line, month)
        refreshIndex(Change.STRUCTURAL)
        onChange(Change.EDIT)
    }

    // ---- ink ----

    /**
     * Replaces an ink block's strokes wholesale. Sidecars are never merged — see the plan.
     *
     * Whole-list only, and there is no append. The drawing screen holds the session and hands over
     * the complete set, so no caller ever reads the current strokes and writes them back — which is
     * what lost strokes when several finished at once, each having read before any had written.
     */
    suspend fun writeInk(nodeId: String, strokes: List<ByteArray>) = locked {
        store.writeInk(nodeId, strokes)
        refreshIndex(Change.INK)
        onChange(Change.INK)
    }

    /**
     * Puts a picture in the workspace. Written before the block that names it, so the file is never
     * referenced by a page that has already been indexed.
     */
    suspend fun writeImage(id: String, bytes: ByteArray) = locked {
        store.writeImage(id, bytes)
        // Committed like ink: a binary blob that arrives occasionally and is worth its own commit
        // rather than being batched behind a burst of typing.
        onChange(Change.INK)
    }

    // ---- archive ----

    /**
     * Moves finished work out of the working set.
     *
     * A task done longer ago than [before] leaves its page: the line is appended to
     * `archive/<pageId>.md` and its own page, if it had one, moves to `archive/pages/`. Both stay in
     * the repo and neither is indexed, which is the whole point — "a few hundred active tasks" has to
     * stay true while the total grows forever, and a list like Inbox otherwise carries every task it
     * has ever held.
     *
     * Nothing is deleted and nothing is irreversible; see [restoreArchived].
     *
     * A finished task whose subtasks are *not* finished stays put. Archiving it would take its
     * children out of the working set with it, and unfinished work must never leave by accident.
     *
     * Each step only once the one before it is on disk: the line in the archive, then gone from its
     * page, then the task's own page. So a sweep that stops anywhere leaves a line in two places or
     * a page without one, never a line or a page in none, and the next sweep finishes it.
     *
     * What leaves is known by its place on the page and not by its id. A line written by hand has no
     * id, nothing here gives it one, and "every line with that id" was then every other such line.
     */
    suspend fun archiveFinished(before: java.time.LocalDate): Int = locked {
        var moved = 0
        val pages = store.readPages()
        // How many lines say each id. One copied by hand carries the id along, and the page is then
        // that line's too.
        val named = pages.flatMap { it.blocks }.filterIsInstance<TaskRef>().groupingBy { it.id }.eachCount()
        val unnamed = pages.filter { it.type == NodeType.TASK && it.id !in named }.groupBy { it.parent }
        telling { changed ->
            pages.map { it.id }.forEach { pageId ->
                // Read again: it may have gone to the archive with the line that names it, and
                // writing it then would bring it back with no line.
                val page = ownPage(pageId) ?: return@forEach
                if (finishSweep(page.id, unnamed[page.id].orEmpty())) changed()

                val (leaving, staying) = page.blocks.withIndex().partition { (i, b) ->
                    b is TaskRef && b.status == TaskStatus.DONE &&
                        b.doneAt != null && b.doneAt < before &&
                        !hasUnfinishedChildren(blockIdOf(b, page.id, page.blocks, i)) &&
                        (b.id.isEmpty() || named[b.id] == 1)
                }
                if (leaving.isEmpty()) return@forEach
                val tasks = leaving.map { it.value as TaskRef }

                // One that is there already was put there by a sweep that stopped, so each in the
                // archive answers for one here: `remove` takes one each time.
                val had = store.readArchivedLines(page.id)
                val spare = had.toMutableList()
                store.writeArchivedLines(page.id, had + tasks.map { PageCodec.encodeBlock(it) }.filterNot { spare.remove(it) })
                changed()
                store.writePage(
                    page.copy(
                        blocks = staying.map { it.value },
                        modifiedAt = Instant.ofEpochMilli(now()),
                        device = device,
                    )
                )
                moved += tasks.size
                tasks.forEach { store.moveToArchive(it.id) }
            }
        }
        moved
    }

    /**
     * Runs [steps], and then tells the index and the sync if it said that something changed —
     * **also when it stopped part-way**, since what it had written by then is on disk. What stopped
     * it is what is thrown, with an index that would not rebuild added to it rather than in its place.
     */
    private suspend fun telling(steps: suspend (changed: () -> Unit) -> Unit) {
        var changed = false
        val stopped = runCatching { steps { changed = true } }.exceptionOrNull()
        val untold = if (!changed) null else runCatching { refreshIndex(Change.STRUCTURAL) }.exceptionOrNull()
        if (changed) onChange(Change.STRUCTURAL)
        if (untold != null) indexOwed = true      // so leaving the app tries again — see [flushIndex]
        if (stopped != null && untold != null && untold !== stopped) stopped.addSuppressed(untold)
        (stopped ?: untold)?.let { throw it }
    }

    /**
     * Takes away those of [unnamed], pages no line names, whose line went from [pageId] to the
     * archive: a sweep stopped between the two. Not one with open work on it, which came from
     * another device since.
     */
    private suspend fun finishSweep(pageId: String, unnamed: List<PageDoc>): Boolean {
        if (unnamed.isEmpty()) return false
        val archived = store.readArchivedLines(pageId).mapNotNullTo(HashSet()) { (PageCodec.decodeBlock(it) as? TaskRef)?.id }
        val left = unnamed.filter { it.id in archived && !hasUnfinishedChildren(it.id) }
        left.forEach { store.moveToArchive(it.id) }
        return left.isNotEmpty()
    }

    /**
     * Brings a page's archived tasks back.
     *
     * Finishing something is not the same as being finished with it, so this exists and is not a
     * convenience: an archive you cannot come back from is a delete with a longer name.
     *
     * [which] are ids, or whole lines as the archive holds them: a line written by hand has no id,
     * and two with one id may say different things. Lines that are the same in every word are put
     * back together, because after that nothing could say which of them had been.
     *
     * The steps of [archiveFinished] the other way: the task's own page, then its line, and the
     * archive lets go last. Asked again after stopping part-way, it does not put a line back twice.
     *
     * **An id goes to one line.** To one that is live if there is one, or else to the last that
     * was archived. Any other comes back with its words and without the id, as a line written by
     * hand would be: dropping it could lose the only copy of something, and two lines with one id
     * are a task the index shows once and the sweep never takes.
     */
    suspend fun restoreArchived(pageId: String, which: Set<String>): Int = locked {
        val page = ownPage(pageId) ?: return@locked 0
        val (coming, staying) = store.readArchivedLines(pageId).map { it to PageCodec.decodeBlock(it) }
            .partition { (line, b) -> b is TaskRef && (line in which || b.id.isNotEmpty() && b.id in which) }
        if (coming.isEmpty()) return@locked 0

        fun said(t: TaskRef) = PageCodec.encodeBlock(t)
        // One with an id that a stopped sweep archived twice is one line. Two without may well be two.
        val tasks = coming.map { it.second as TaskRef }.distinctBy { if (it.id.isEmpty()) Any() else said(it) }
        val owner = (tasks + page.blocks.filterIsInstance<TaskRef>()).associate { it.id to said(it) }
        val elsewhere = store.readPages().filter { it.id != pageId }.flatMap { it.blocks }.mapNotNullTo(HashSet()) { (it as? TaskRef)?.id }
        val here = page.blocks.mapTo(ArrayList()) { PageCodec.encodeBlock(it) }
        val back = tasks.map { if (it.id.isEmpty() || owner[it.id] == said(it) && it.id !in elsewhere) it else it.copy(id = "") }
            .filterNot { here.remove(said(it)) }

        telling { changed ->
            changed()
            tasks.forEach { store.restoreFromArchive(it.id) }
            store.writePage(
                page.copy(
                    blocks = page.blocks + back,
                    modifiedAt = Instant.ofEpochMilli(now()),
                    device = device,
                )
            )
            store.writeArchivedLines(pageId, staying.map { it.first })
        }
        coming.size
    }

    /** How many finished tasks are currently out of the working set. */
    fun archivedCount(): Int = store.archivedPageIds().sumOf { store.readArchivedLines(it).size }

    /**
     * Brings everything back, from every page.
     *
     * The escape hatch, and the reason archiving can be offered at all before there is a screen for
     * browsing it: whatever happens, one action undoes the whole thing. A feature that moves your
     * work needs a way back that requires no understanding of where it went.
     */
    suspend fun restoreAllArchived(): Int = withContext(Dispatchers.IO) {
        var restored = 0
        store.archivedPageIds().forEach { pageId ->
            restored += restoreArchived(pageId, store.readArchivedLines(pageId).toSet())
        }
        restored
    }

    /** True when anything beneath [taskId] is still open. Read from the index, which is a fine map. */
    private suspend fun hasUnfinishedChildren(taskId: String): Boolean =
        index.children(taskId).any { !it.done }

    // ---- helpers ----

    /** Which page holds this node's line. The index is a fine lookup even though files are truth. */
    private suspend fun homePageOf(nodeId: String): String? =
        index.node(nodeId)?.parentId

    /**
     * [homePageOf] for a line that is about to leave, **on a page of this workspace**.
     *
     * The index has one row for an id, not one per workspace, so where two workspaces hold the same
     * id — a move that died half way leaves that — it names whichever was rebuilt last. When that
     * is not this one, the files here are asked instead.
     */
    private suspend fun homeHere(nodeId: String): String? {
        val row = index.node(nodeId) ?: return null
        if (row.workspaceId == store.id) return row.parentId
        return store.readPages().firstOrNull { indexOfBlock(it, nodeId) >= 0 }?.id
    }

    private fun blockOf(type: String, id: String, text: String, indent: Int, author: String? = null): Block = when (type) {
        NodeType.TASK -> TaskRef(id = id, title = text, indent = indent, author = author)
        NodeType.HEADING -> Heading(text, indent)
        NodeType.BULLET -> Bullet(text, indent)
        NodeType.NUMBERED -> Numbered(text, indent)
        NodeType.INK -> InkRef(id, indent)
        NodeType.IMAGE -> ImageRef(text, indent)
        else -> Prose(text, indent)
    }

    /**
     * The id a block is known by, and it has to agree with [PageMapper.toRows] exactly.
     *
     * An event carries its own `^id` there, so it has to carry it here too — otherwise the index
     * files an event under `s1` while every edit looks for it at `page~3`, and nothing that goes
     * through [editBlock] ever finds one.
     */
    /**
     * Where on [page] the block known as [nodeId] sits, or -1.
     *
     * By position, never by `indexOf`. That is equality, and two blank paragraphs — or two bullets
     * that say the same thing, or the same picture twice — are equal: the lower one was looked up
     * as the upper one, its own id matched nothing, and whatever was being asked for quietly did
     * not happen, or happened at the bottom of the page instead.
     */
    private fun indexOfBlock(page: PageDoc, nodeId: String?): Int {
        if (nodeId == null) return -1
        page.blocks.forEachIndexed { i, b -> if (blockIdOf(b, page.id, page.blocks, i) == nodeId) return i }
        return -1
    }

    private fun blockIdOf(b: Block, pageId: String, all: List<Block>, index: Int = -1): String =
        when (b) {
            is TaskRef -> b.id.ifEmpty { PageMapper.blockId(pageId, if (index >= 0) index else all.indexOf(b)) }
            is EventRef -> b.id.ifEmpty { PageMapper.blockId(pageId, if (index >= 0) index else all.indexOf(b)) }
            is InkRef -> b.id
            else -> PageMapper.blockId(pageId, if (index >= 0) index else all.indexOf(b))
        }

    private companion object {
        /**
         * How long typing has to stop before the index catches up.
         *
         * Long enough to swallow a burst at any plausible typing speed, short enough that stepping
         * back to a list right after typing does not show the old title for a visible beat. This is
         * not the commit cadence — [ie.shoonya.yantra.data.sync.CommitPolicy] measures that in
         * seconds, because a commit is a much larger thing than refreshing a cache.
         */
        const val INDEX_QUIET_MS = 200L
    }

}
