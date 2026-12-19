package ie.shoonya.yantra.data.search

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.SearchNode
import ie.shoonya.yantra.data.db.SearchTag
import java.time.LocalDate
import java.time.ZoneOffset

/** What a result is, which decides how it is described and where a tap on it goes. */
enum class SearchKind { LIST, SMART_LIST, TASK, EVENT }

/**
 * Where a result stands, in the order results are shown.
 *
 * The order is the ranking's first key — see [SearchEngine]. Only a task can be anything but
 * [OPEN]: a list is never finished, and an event passes rather than being done.
 */
enum class SearchState { OPEN, DONE, ARCHIVED }

/**
 * A finished task that has left the working set, as its archive files describe it.
 *
 * Archived tasks are deliberately not in the index — that is the point of moving them — so search
 * is handed them separately, read from the same files the Archive screen reads. [lines] is whatever
 * was written on the task's own page, if it had one.
 */
data class ArchivedEntry(
    val workspaceId: String,
    /** The page it was archived from, which is still in the index and still has a name. */
    val fromPageId: String,
    val id: String,
    val title: String,
    val doneAt: LocalDate?,
    val labels: List<String> = emptyList(),
    val lines: List<String> = emptyList(),
)

/** One line written on a page. [id] is the line's own node, kept for a page that can scroll to it. */
class SearchLine internal constructor(val id: String?, val text: Searchable)

/**
 * One thing search can return: something that opens as a page, with what is written on it.
 *
 * This is the unit of matching, and that is the decision that makes a note findable. A query is
 * tested against the whole document — its title, its lines, its tags — so a word that appears only
 * in a note under a task still finds *the task*, which is the thing that can be opened.
 */
class SearchDoc internal constructor(
    val id: String,
    val workspaceId: String,
    val kind: SearchKind,
    val state: SearchState,
    /**
     * When this last changed, as far as the index knows.
     *
     * The index stamps a line with its *page's* modified time, so this is the later of the page
     * the task is written on and the task's own page. Coarser than per-task, and the honest
     * granularity: nothing in a workspace records when one line changed.
     */
    val updatedAt: Long,
    val title: Searchable,
    val lines: List<SearchLine>,
    val tags: List<Searchable>,
    /** The list this lives in. Null for a list itself. */
    val listTitle: String?,
    /** The task whose page this is written on, when it is not written straight onto a list. */
    val parentTitle: String?,
    /**
     * The words of [listTitle] and [parentTitle].
     *
     * Matched but never enough on their own: "groceries milk" should find *Buy milk* in the
     * Groceries list, and "groceries" alone should not return every task that happens to be in it.
     */
    val context: Searchable,
)

/**
 * Everything searchable, cut into words once.
 *
 * Built off the main thread whenever the index changes, so that a keystroke costs a pass over
 * words that are already folded rather than a pass over the database. It holds no state of its
 * own: it is a pure function of the rows it was given, which is the whole of how it stays in step
 * with the files — there is nothing here that could fall behind.
 */
class SearchCorpus internal constructor(val docs: List<SearchDoc>) {

    companion object {
        val EMPTY = SearchCorpus(emptyList())

        /** A node of these types opens as a page of its own. */
        private fun kindOf(type: String): SearchKind? = when (type) {
            NodeType.TASK -> SearchKind.TASK
            NodeType.LIST -> SearchKind.LIST
            NodeType.SMART_LIST -> SearchKind.SMART_LIST
            NodeType.EVENT -> SearchKind.EVENT
            else -> null
        }

        /**
         * The lines that are *content*: what is written on a page rather than a page in itself.
         *
         * A subtask is not here, and that is deliberate. It is a task — it has a page, a glyph, a
         * done state — so it is a result of its own, placed by naming its parent, rather than a
         * snippet under the parent that opens the wrong page when tapped.
         */
        private val LINES = setOf(NodeType.PARAGRAPH, NodeType.HEADING, NodeType.BULLET, NodeType.NUMBERED)

        fun build(
            nodes: List<SearchNode>,
            tags: List<SearchTag> = emptyList(),
            archived: List<ArchivedEntry> = emptyList(),
        ): SearchCorpus {
            val byId = HashMap<String, SearchNode>(nodes.size * 2)
            nodes.forEach { byId[it.id] = it }
            // A link is shown, and found, by what its target is called *now* — the label stored in
            // the file is only what it was called when the link was made.
            val title: (String) -> String? = { id -> byId[id]?.title?.takeIf { it.isNotBlank() } }

            val linesOf = HashMap<String, MutableList<SearchNode>>()
            for (n in nodes) {
                val parent = n.parentId ?: continue
                if (n.type in LINES && !n.title.isNullOrBlank()) linesOf.getOrPut(parent) { ArrayList() } += n
            }
            val tagsOf = HashMap<String, MutableList<String>>()
            for (t in tags) tagsOf.getOrPut(t.nodeId) { ArrayList() } += t.name
            // Every task on a page lives in the same place, so the walk up to its list — and the
            // cutting of that list's name into words — is done once a page, not once a task.
            val places = HashMap<String, Place>()
            fun placeFor(pageId: String?): Place =
                if (pageId == null) NOWHERE else places.getOrPut(pageId) { placeOf(pageId, byId, title) }

            val docs = ArrayList<SearchDoc>()
            for (n in nodes) {
                val kind = kindOf(n.type) ?: continue
                val written = linesOf[n.id]?.sortedBy { it.rank }.orEmpty()
                // Nothing to be found by. A sitting is the usual case: an event with no name of its
                // own, which draws with its task's.
                if (n.title.isNullOrBlank() && written.isEmpty()) continue
                val place = placeFor(n.parentId)
                docs += SearchDoc(
                    id = n.id,
                    workspaceId = n.workspaceId,
                    kind = kind,
                    state = if (kind == SearchKind.TASK && n.done) SearchState.DONE else SearchState.OPEN,
                    updatedAt = maxOf(n.updatedAt, written.maxOfOrNull { it.updatedAt } ?: 0L),
                    title = SearchText.of(n.title, title),
                    lines = written.map { SearchLine(it.id, SearchText.of(it.title, title)) },
                    tags = tagsOf[n.id].orEmpty().map { SearchText.of(it) },
                    listTitle = place.list,
                    parentTitle = place.parent,
                    context = place.words,
                )
            }

            archived.forEachIndexed { i, a ->
                // An archived task hangs off the page it left. That page is a list, or — for a
                // finished subtask — the task it was under.
                val from = byId[a.fromPageId]
                val place = placeFor(a.fromPageId)
                docs += SearchDoc(
                    // A line written by hand may carry no id. It is never opened by one — a tap on
                    // an archived result goes to the archive — so this only has to be unique.
                    id = a.id.ifEmpty { "${a.fromPageId}~archived~$i" },
                    workspaceId = a.workspaceId.ifEmpty { from?.workspaceId.orEmpty() },
                    kind = SearchKind.TASK,
                    state = SearchState.ARCHIVED,
                    updatedAt = a.doneAt?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli() ?: 0L,
                    title = SearchText.of(a.title, title),
                    lines = a.lines.filter { it.isNotBlank() }.map { SearchLine(null, SearchText.of(it, title)) },
                    tags = a.labels.map { SearchText.of(it) },
                    listTitle = place.list,
                    parentTitle = place.parent,
                    context = place.words,
                )
            }
            return SearchCorpus(docs)
        }

        private class Place(val list: String?, val parent: String?, val words: Searchable)

        private val NOWHERE = Place(null, null, Searchable.EMPTY)

        /**
         * Where something written on the page [pageId] lives: the task whose page that is, if it
         * is a task's, and the list above them both.
         *
         * Walks up to the owning list rather than looking one level up, for the reason
         * `NodeDao.taskOrigins` does: a subtask's parent is another task. Capped at twelve, because
         * a malformed workspace can name a cycle and a walk that meets one does not come back.
         */
        private fun placeOf(
            pageId: String,
            byId: Map<String, SearchNode>,
            title: (String) -> String?,
        ): Place {
            val page = byId[pageId]
            val parent = page?.takeIf { it.type == NodeType.TASK || it.type == NodeType.EVENT }
            var at = page
            var depth = 0
            while (at != null && at.type != NodeType.LIST && depth < 12) {
                at = at.parentId?.let { byId[it] }
                depth++
            }
            val list = at?.takeIf { it.type == NodeType.LIST }
            val listTitle = list?.let { name(it, title) }
            val parentTitle = parent?.let { name(it, title) }
            val words = listOfNotNull(listTitle, parentTitle).joinToString(" ")
            return Place(listTitle, parentTitle, if (words.isEmpty()) Searchable.EMPTY else SearchText.of(words))
        }

        private fun name(node: SearchNode, title: (String) -> String?): String? =
            node.title?.takeIf { it.isNotBlank() }?.let { SearchText.shown(it, title).trim() }
    }
}
