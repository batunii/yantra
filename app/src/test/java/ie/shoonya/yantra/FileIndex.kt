package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.data.workspace.IndexPort
import ie.shoonya.yantra.data.workspace.WorkspaceIndex
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore

/**
 * The index a unit test runs the write path against: what the files said the last time anybody
 * asked for a rebuild, held in memory.
 *
 * It stands where Room stands in the app and behaves the way Room does in the one respect that
 * matters to these tests — **it is only as fresh as its last rebuild**. A write that defers its
 * rebuild leaves this describing the page as it was, exactly as it leaves Room, so a test can see
 * what a screen would have been reading in that window.
 *
 * And in a second: **one row for an id, whichever workspaces say it**, because `id` is the table's
 * key. Where two do — a move that died half way — the row is the one of whichever was rebuilt last.
 */
internal class FileIndex : IndexPort {
    private val byWorkspace = LinkedHashMap<String, WorkspaceIndex>()
    private val rows = LinkedHashMap<String, NodeEntity>()
    var rebuilds = 0
        private set

    override suspend fun node(id: String): NodeEntity? = rows[id]

    override suspend fun children(parentId: String): List<NodeEntity> =
        rows.values.filter { it.parentId == parentId }.sortedBy { it.rank }

    override suspend fun rebuild(store: WorkspaceStore): List<String> {
        rebuilds++
        val index = WorkspaceReconciler.read(store, now = 0L)
        byWorkspace[store.id] = index
        rows.values.removeAll { it.workspaceId == store.id }
        // A parent that is not in the workspace is dropped, as Indexer.inParentOrder drops it.
        val ids = index.nodes.mapTo(HashSet()) { it.id }
        index.nodes.forEach { rows[it.id] = if (it.parentId in ids) it else it.copy(parentId = null) }
        return index.problems
    }

    fun of(workspaceId: String): WorkspaceIndex = byWorkspace.getValue(workspaceId)
}
