package ie.shoonya.yantra.data.workspace

import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.Trace
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Every workspace the app has open, and the writer for each.
 *
 * The repositories are global but a write is not — it belongs to whichever repo the node came from.
 * So mutations resolve their writer here, from the node's `workspace_id`. Today there is one entry
 * and the lookup is trivial; the shape is what multiple repos need, and putting it in now costs
 * nothing while retrofitting it later would mean touching every mutation twice.
 */
class Workspaces internal constructor(
    /** One index over every workspace — see [IndexPort] for why it is not the database itself. */
    private val index: IndexPort,
    private val device: String?,
    /** Where deferred index rebuilds run. Null keeps every write's rebuild inline. */
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
    /**
     * Who a new task in a workspace is by — see [ie.shoonya.yantra.data.format.TaskRef.author].
     * Null for a workspace whose tasks should carry no author, which is Personal.
     */
    private val authorOf: (workspaceId: String) -> String? = { null },
    /** Told about every write, with the workspace it belongs to, so commits can be scheduled. */
    private val onChange: (String, ie.shoonya.yantra.data.sync.Change) -> Unit = { _, _ -> },
) {
    /** The app's constructor: the index is Room, filled by [indexer]. */
    constructor(
        db: AppDatabase,
        indexer: Indexer,
        device: String?,
        scope: kotlinx.coroutines.CoroutineScope? = null,
        authorOf: (workspaceId: String) -> String? = { null },
        onChange: (String, ie.shoonya.yantra.data.sync.Change) -> Unit = { _, _ -> },
    ) : this(RoomIndex(db, indexer), device, scope, authorOf, onChange)

    private val stores = LinkedHashMap<String, WorkspaceStore>()
    private val writers = LinkedHashMap<String, WorkspaceWriter>()

    /**
     * The ids of the workspaces open right now, as something a screen can watch.
     *
     * [isOpen] answers for the moment it is asked, and a screen that asked once kept the answer:
     * Home built its "List lives in" picker from `openWorkspaces()` at construction, and that list
     * is filtered by [isOpen]. Anything that reached Home before seeding had opened the linked
     * repositories — a cold start from a widget or a reminder skips the splash that waits for it —
     * saw only Personal, decided there was nothing to choose between, and never looked again. The
     * same for a repository linked while Home was already alive. Publishing the set lets the
     * picker follow the truth instead of a snapshot of it.
     */
    private val _openIds = MutableStateFlow<Set<String>>(emptySet())
    val openIds: StateFlow<Set<String>> = _openIds.asStateFlow()

    /** Adds a workspace, scaffolding it if the directory is new. Returns true if it was scaffolded. */
    fun open(id: String, root: File, name: String): Boolean {
        val store = WorkspaceStore(root, id)
        val fresh = !store.exists
        if (fresh) store.scaffold(name, System.currentTimeMillis())
        // An existing directory was scaffolded by whatever build made it, so it is missing every
        // built-in field added since. Filling those in on open is the only migration this format
        // needs: the file is the truth, and the truth simply has one more line in it now.
        else {
            // First, before anything is written through one: a link checked out by a build that still
            // made them. See GitRepo.withoutLinks.
            store.flattenLinks()
            store.ensureBuiltInProperties()
            store.upgradeFormat()
            // Every workspace made before the `.tmp` suffix was declared to git has a directory
            // `git add .` will walk while a keystroke is mid-rename, and one of those is how a sync
            // dies with ENOENT on a file that was never an edit. See WorkspaceStore.ensureGitignore.
            store.ensureGitignore()
            // A registry written by a build that could say one name twice — see LabelRegistry.
            store.mergeDuplicateLabels()
        }
        stores[id] = store
        writers[id] = WorkspaceWriter(store, index, device, scope, author = { authorOf(id) }) {
            onChange(id, it)
        }
        _openIds.value = stores.keys.toSet()
        return fresh
    }

    /** Forgets a workspace. The files stay on disk; the caller decides whether to delete them. */
    fun close(id: String) {
        stores.remove(id)
        writers.remove(id)
        _openIds.value = stores.keys.toSet()
    }

    val all: Collection<WorkspaceStore> get() = stores.values

    fun store(id: String): WorkspaceStore? = stores[id]

    fun writer(id: String): WorkspaceWriter? = writers[id]

    /** The one workspace, while there is only one. The switcher replaces this. */
    fun primary(): WorkspaceWriter = writers.values.first()

    /**
     * The local workspace, asked for by name rather than by being first.
     *
     * Smart lists live here, and that has to survive [primary] coming to mean "whichever workspace
     * you are currently in". A smart list is a view over repos, not a thing inside one: it can name
     * any of them, so no repo it names can own it without becoming unreadable when cloned alone.
     * Personal is the only workspace that is always present — seeding creates it unconditionally and
     * `forgetWorkspace` refuses to remove it — which makes it the one place a cross-repo view can
     * sit and still be found. Following a switcher would scatter them across repos that cannot hold
     * them.
     *
     * Falls back to first only for the moment before seeding has opened anything.
     */
    fun personal(): WorkspaceWriter = writers[""] ?: writers.values.first()

    /** Whether this device has the given workspace open. See [Filter.workspacesNamed]. */
    fun isOpen(id: String): Boolean = stores.containsKey(id)

    /**
     * Workspaces written by a newer build than this one, and so open read-only.
     *
     * Reported alongside the other things a rebuild could not make sense of, because that is what
     * this is from the app's point of view: a workspace it can read and must not write. Nothing
     * shows it to anyone yet — see [WorkspaceStore.isAhead].
     */
    fun aheadIds(): List<String> = stores.values.filter { it.isAhead }.map { it.id }

    fun primaryStore(): WorkspaceStore = stores.values.first()

    /**
     * The writer that owns [nodeId], found through the index.
     *
     * Using the index to route a write is not a contradiction of files-are-truth: the index is a
     * map of what the files say, and "which repo is this node in" is exactly the sort of question a
     * map is for. Falls back to the primary for a node that does not exist yet.
     */
    suspend fun writerFor(nodeId: String?): WorkspaceWriter {
        val ws = nodeId?.let { index.node(it)?.workspaceId }
        return ws?.let { writers[it] } ?: primary()
    }

    /**
     * [WorkspaceWriter.addBlock], in whichever workspace [parentId] is in.
     *
     * Asked again on an empty answer: the page may have moved to another workspace while this waited
     * for it, and by now the index says where.
     */
    suspend fun addBlock(
        parentId: String, type: String, title: String?, afterId: String? = null, indent: Int = 0,
    ): String =
        writerFor(parentId).addBlock(parentId, type, title, afterId, indent)
            .ifEmpty { writerFor(parentId).addBlock(parentId, type, title, afterId, indent) }

    /**
     * Moves a node, and everything under it, to a page in another workspace — CALENDAR_PLAN.md §28.
     *
     * **Why this cannot be [WorkspaceWriter.reparent].** A writer owns one store. `reparent` looks
     * the destination page up in its own, so across workspaces it found nothing, appended the line
     * to a page it had just invented in the *source* repo, and left the node in neither place a
     * person could reach. Nothing exercised it, because until now no screen offered the move.
     *
     * Ordered so that a failure in the middle leaves **two copies rather than none**: the files are
     * copied in first, then the line changes hands, and only then are the originals removed. A
     * duplicate is a thing somebody can delete; a page that stopped existing halfway through a move
     * is not.
     */
    suspend fun moveAcross(nodeId: String, newParent: String) {
        // **Asked again rather than given up on.** Every lookup below used to be `?: return`, so a
        // move that arrived while the index was being rebuilt did nothing at all — no line written,
        // no file touched, nothing said. From the outside that is "moving an event to a list does
        // not work the first time", because the second attempt lands after the rebuild and works.
        // See [awaitPresent] for why a miss is not the same as an absence.
        //
        // And every failure says so now. A move that cannot happen is worth a line in the log even
        // when nothing crashes: silence is what made this one cost a bug report rather than a
        // glance.
        //
        // `from` is the workspace the index shows the node in, which is the copy on screen. Where a
        // move died half way there are two and one row; see [leftBehind].
        val node = awaitPresent { index.node(nodeId) }
            ?: return Trace.warn("move", "no node ${Trace.id(nodeId)} to move")
        val from = node.workspaceId
        val to = awaitPresent { index.node(newParent) }?.workspaceId
            ?: return Trace.warn("move", "no list ${Trace.id(newParent)} to move into")
        if (from == to) {
            val writer = writers[from]
                ?: return Trace.warn("move", "no writer for workspace '${from}'")
            node.parentId?.let { leftBehind(listOf(nodeId), to)[nodeId]?.moveLineTo(writer, nodeId, it) }
            writer.reparent(nodeId, newParent)
            return
        }
        val sourceWriter = writers[from] ?: return Trace.warn("move", "no writer for '${from}'")
        val destWriter = writers[to] ?: return Trace.warn("move", "no writer for '${to}'")

        // **Written there before it is taken from here**, and **both workspaces held throughout**.
        //
        // The order used to be: copy the files, take the line out of the source, put it on the
        // destination, delete the source files. That lost a node that is only a line — a meeting
        // tapped off a calendar — when anything stopped the put: one event node made at 21:30 was
        // in neither list by 21:43. Then it became copy, put, take — but as four calls, each taking
        // and releasing one workspace's lock, so a sync or a widget writing into the task's page in
        // between had its write deleted with the page (review finding H2). The writer now does the
        // whole move under both writers' locks, and under the one a sync holds while it rewrites
        // files; see [WorkspaceWriter.moveLineTo].
        sourceWriter.moveLineTo(destWriter, nodeId, newParent)
    }

    /**
     * Moves several nodes, each with what is indented under it, to the end of [targetId].
     *
     * The many-at-once form of [moveAcross], and not a loop over it: see
     * [WorkspaceWriter.moveLines] for what "as one thing" buys and for the order they arrive in.
     * The nodes may come from several pages and from several workspaces. Those already in the
     * destination's workspace are one write per file; those from another are carried the way
     * [moveAcross] carries one — files copied in, lines put down, and only then anything removed,
     * so a failure in the middle leaves two copies rather than none.
     *
     * Returns how many of [nodeIds] moved. Ones that are already on [targetId], that no longer
     * exist, or that [targetId] is itself inside, are left alone and not counted.
     */
    suspend fun moveNodes(nodeIds: List<String>, targetId: String): Int {
        val to = awaitPresent { index.node(targetId) }?.workspaceId
            ?: return 0.also { Trace.warn("move", "no list ${Trace.id(targetId)} to move into") }
        val destWriter = writers[to] ?: return 0.also { Trace.warn("move", "no writer for '${to}'") }

        // By the workspace each is in now, keeping the order they were given in within each.
        val byWorkspace = LinkedHashMap<String, MutableList<String>>()
        nodeIds.distinct().forEach { id ->
            val from = index.node(id)?.workspaceId
                ?: return@forEach Trace.warn("move", "no node ${Trace.id(id)} to move")
            byWorkspace.getOrPut(from) { ArrayList() } += id
        }
        var moved = 0
        byWorkspace.forEach { (from, ids) ->
            if (from == to) {
                leftBehind(ids, to).forEach { (id, writer) ->
                    val home = index.node(id)?.parentId ?: return@forEach
                    val finished = writer.moveLinesTo(destWriter, listOf(id), home)
                    if (home == targetId) moved += finished
                }
                moved += destWriter.moveLines(ids, targetId)
                return@forEach
            }
            val sourceWriter = writers[from] ?: return@forEach Trace.warn("move", "no writer for '${from}'")
            // One call holding both workspaces, so nothing written in the middle is struck with
            // lines copied before it landed — see [WorkspaceWriter.moveLinesTo].
            moved += sourceWriter.moveLinesTo(destWriter, ids, targetId)
        }
        return moved
    }

    /**
     * Those of [nodeIds] that are also a line in a workspace other than [here], and that workspace:
     * what a move to [here] that died half way leaves. The index has one row for the two, so once it
     * shows the copy, asking again is a move within [here] and would leave the original where it was.
     * That is finished first, onto the page the copy is on; if the copy has been edited since, it is
     * refused and logged.
     */
    private suspend fun leftBehind(nodeIds: List<String>, here: String): Map<String, WorkspaceWriter> =
        writers.filterKeys { it != here }.values.flatMap { w -> w.holding(nodeIds.toSet()).map { it to w } }.toMap()

    /** Applies any index rebuild a deferred edit still owes. The app going to the background. */
    suspend fun flushIndexes() = writers.values.forEach { it.flushIndex() }

    /**
     * Rebuilds every workspace's index — a cold start, or after a sync.
     *
     * One workspace failing must never cost the others, and it must never cost the app. This runs
     * inside the job the splash joins, on a scope with a `SupervisorJob` and **no exception
     * handler** — a supervisor stops a sibling being cancelled, it does not stop the throw reaching
     * the thread's uncaught handler, so anything escaping here is process death at launch. The
     * screen that could remove the offending workspace is behind that splash, which makes the
     * failure unrecoverable from inside the app: reinstalling is the only way out, and that wipes
     * the local workspace with it.
     *
     * A rebuild is a single transaction, so a workspace that throws keeps whatever its tables last
     * held rather than half of a new index — empty, on a cold start. Degraded and reported beats
     * absent. [Indexer.forget] because the memo of "what these tables hold" cannot be trusted once
     * a rebuild has failed part-way; the next attempt writes everything again.
     */
    suspend fun reindexAll(): List<String> = stores.values.flatMap { store ->
        // Still indexed, and deliberately: read-only means readable. A workspace from a newer
        // build that came back empty would look broken rather than protected, and the whole point
        // is that its files are fine — it is this build's writing that is not to be trusted.
        val ahead = if (!store.isAhead) emptyList() else listOf(
            "workspace '${store.id}' is format ${store.formatVersion} and this build reads " +
                "${WorkspaceStore.FORMAT_VERSION}: it is open read-only and edits will be refused",
        )
        ahead + try {
            index.rebuild(store)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e     // never a failure — the caller going away must stay cancellation
        } catch (t: Throwable) {
            index.forget(store.id)
            listOf("workspace '${store.id}' could not be indexed and was left as it was: $t")
        }
    }
}
