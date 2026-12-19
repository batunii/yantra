package ie.shoonya.yantra.data.repo

import ie.shoonya.yantra.data.db.AppDatabase
import ie.shoonya.yantra.data.search.ArchivedEntry
import ie.shoonya.yantra.data.search.SearchArchive
import ie.shoonya.yantra.data.search.SearchCorpus
import ie.shoonya.yantra.data.search.SearchEngine
import ie.shoonya.yantra.data.search.SearchResults
import ie.shoonya.yantra.data.workspace.Workspaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * The door between the search screen and what it searches.
 *
 * Nothing here is an index of its own. [corpus] is the Room index read whole and cut into words,
 * re-read whenever Room says the rows changed — so an edit, an import and a sync reach search by
 * the route they reach every other screen, and there is no second copy that could be stale. See
 * [ie.shoonya.yantra.data.db.SearchDao] for why that, and not FTS.
 */
class SearchRepository(db: AppDatabase, private val workspaces: Workspaces) {

    private val dao = db.searchDao()

    /** What the archive files said the last time they were read. See [refreshArchive]. */
    private val archived = MutableStateFlow<List<ArchivedEntry>>(emptyList())

    /**
     * Everything searchable, rebuilt when the index or the archive changes.
     *
     * Conflated, because a sync can write a dozen times in a second and only the last state is
     * worth cutting into words. Built on a background dispatcher: it is a pass over every line.
     */
    fun corpus(): Flow<SearchCorpus> =
        combine(dao.nodes(), dao.tags(), archived) { nodes, tags, old ->
            SearchCorpus.build(nodes, tags, old)
        }.conflate().flowOn(Dispatchers.Default)

    /**
     * Reads the archive again.
     *
     * Called when the search screen is shown rather than watched for, because nothing announces a
     * change to those files: they are outside the index, so Room has nothing to invalidate.
     */
    suspend fun refreshArchive() = withContext(Dispatchers.IO) {
        archived.value = workspaces.all.toList().flatMap { store ->
            runCatching { SearchArchive.read(store) }.getOrDefault(emptyList())
        }
    }

    /**
     * Runs one query, off the main thread, and stops if the caller has stopped waiting.
     *
     * The engine is plain code with no suspension points, so cancelling the coroutine would not
     * interrupt it on its own; the checkpoint is where it looks up and notices.
     */
    suspend fun search(
        corpus: SearchCorpus,
        query: String,
        limit: Int = SearchEngine.LIMIT,
    ): SearchResults = withContext(Dispatchers.Default) {
        val job = coroutineContext.job
        SearchEngine.search(corpus, query, limit) { job.ensureActive() }
    }
}
