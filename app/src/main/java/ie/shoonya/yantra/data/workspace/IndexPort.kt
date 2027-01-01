package ie.shoonya.yantra.data.workspace

import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.data.db.NodeEntity

/**
 * What the write path asks of the index, and nothing else.
 *
 * A write needs the index for exactly two things: to be told where a node lives (the index is a map
 * of what the files say, and "which page holds this line" is a question for a map), and to be
 * brought up to date once the file has changed. Naming those two here, rather than handing the
 * writer a whole database, is what lets [WorkspaceWriter] be tested on a plain JVM — the test
 * answers both questions by reading the files, which is also the definition of the index being
 * right.
 */
internal interface IndexPort {
    suspend fun node(id: String): NodeEntity?

    /** A page's lines, in the order the page has them. */
    suspend fun children(parentId: String): List<NodeEntity>

    /** Reads the workspace again. Returns whatever it could not resolve. */
    suspend fun rebuild(store: WorkspaceStore): List<String>

    /** Drops any memory of what a workspace's rows were, after a rebuild of it failed part-way. */
    fun forget(workspaceId: String) {}
}

/** The index the app runs on: Room, filled by the one [Indexer]. */
internal class RoomIndex(private val db: AppDatabase, private val indexer: Indexer) : IndexPort {
    override suspend fun node(id: String) = db.nodeDao().byId(id)
    override suspend fun children(parentId: String) = db.nodeDao().childrenOnce(parentId)
    override suspend fun rebuild(store: WorkspaceStore) = indexer.rebuild(store)
    override fun forget(workspaceId: String) = indexer.forget(workspaceId)
}
