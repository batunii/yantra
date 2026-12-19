package ie.shoonya.yantra.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * A node as search reads it: the eight columns it needs, and none of the rest.
 *
 * [rank] is here because a page's lines have to come back in the order they are written — a
 * snippet is "the first line that says it", and first has to mean first on the page.
 */
data class SearchNode(
    val id: String,
    @ColumnInfo(name = "workspace_id") val workspaceId: String,
    @ColumnInfo(name = "parent_id") val parentId: String?,
    val type: String,
    val title: String?,
    val done: Boolean,
    val rank: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** One tag on one node, by name — a task's tags are words it can be found by. */
data class SearchTag(
    @ColumnInfo(name = "node_id") val nodeId: String,
    val name: String,
)

/**
 * What search reads from the index.
 *
 * ## Why this is a plain read, and not an FTS table
 *
 * Search here is **the index, read whole, and matched in Kotlin** — see
 * [ie.shoonya.yantra.data.search.SearchEngine]. There is no `node_fts`, no migration, and nothing
 * to keep in step.
 *
 * - **The working set is small on purpose.** Archiving exists so that it stays at "a few hundred
 *   active tasks"; with their notes that is a few thousand short lines, which a phone reads in
 *   tens of milliseconds and matches in less. FTS earns its keep at a hundred times that.
 * - **A second index is a second thing to keep true.** The rows are already rewritten by every
 *   edit, import and sync, and Room wakes this query when they are. An FTS table would hang
 *   triggers off `node`, on a write path that was tuned so that renaming a task is one UPDATE.
 * - **SQLite cannot do the matching that was asked for.** `LIKE` folds case for ASCII only, so
 *   `É` would not find `é`; it has no idea where a word begins, so "art" finds "start"; and FTS4's
 *   tokenizer would index a link's id as a dozen words of hex. Either way the real matching would
 *   still be done afterwards in Kotlin, on rows SQL had already wrongly thrown away.
 * - **It can be tested.** The unit tests here run on the JVM without a database. Matching that
 *   lives in Kotlin is covered by them; matching that lives in SQL would be covered by nothing
 *   that runs without a device.
 *
 * If a workspace ever does hold a hundred thousand lines, this is the seam: an FTS4 table would
 * replace [nodes] as the source of *candidates*, and the matcher and the ranking would not change.
 */
@Dao
interface SearchDao {

    /**
     * Every node that carries words: the things that open as a page, and the lines written on them.
     *
     * Ink and images are left out because neither holds text — an image's `title` is a file name —
     * and a group because it is a banner on Home with no page to arrive at.
     *
     * **Deliberately not scoped to a workspace**, unlike nearly every other query on this table.
     * Search is the one question that is meant to cross them: you are looking for a thing precisely
     * because you do not remember where you put it. The index only ever holds workspaces that are
     * open, so "everything in it" is the right reach.
     */
    @Query(
        """
        SELECT id, workspace_id, parent_id, type, title, done, rank, updated_at
          FROM node
         WHERE deleted_at IS NULL
           AND type IN ('list','smart_list','task','event','paragraph','heading','bullet','numbered')
        """
    )
    fun nodes(): Flow<List<SearchNode>>

    /** Every tag on every node, by name. */
    @Query(
        """
        SELECT nl.node_id AS node_id, l.name AS name
          FROM node_label nl
          JOIN label l ON l.id = nl.label_id
        """
    )
    fun tags(): Flow<List<SearchTag>>
}
