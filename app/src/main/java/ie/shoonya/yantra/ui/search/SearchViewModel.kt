package ie.shoonya.yantra.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.data.repo.SearchRepository
import ie.shoonya.yantra.data.search.SearchCorpus
import ie.shoonya.yantra.data.search.SearchHit
import ie.shoonya.yantra.data.search.SearchText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One result with its place already written out, so a row only draws. */
data class SearchRow(val hit: SearchHit, val where: String)

/** What the screen has to show for the query it last finished. Null until there has been one. */
data class SearchFound(
    val query: String,
    val rows: List<SearchRow>,
    /** How many matched in all; more than [rows] when the list was cut. */
    val total: Int,
)

/**
 * Search, as the screen sees it.
 *
 * The one thing held as Compose state rather than a flow is [text], and that is not a style
 * choice: a text field whose value takes a trip through a flow gets it back a frame late, and a
 * fast typist's next keystroke lands on the stale one — letters arrive out of order. The field
 * reads and writes [text] directly; the flow beside it is only what search listens to.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(private val container: AppContainer) : ViewModel() {

    // Made here rather than taken from the container, which has no entry for it yet. It holds
    // nothing between screens — the corpus lives only while somebody is searching — so one per
    // screen costs nothing a shared one would save.
    private val repo = SearchRepository(container.db, container.workspaces)

    /** Each task's row facts (the shared feed), for a task hit's line — looked up, never queried. */
    val rowMeta = ie.shoonya.yantra.ui.components.rowMetaFeed(container)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    private val recents = RecentSearches(container.app)

    var text by mutableStateOf("")
        private set

    private val typed = MutableStateFlow("")

    fun onQuery(value: String) {
        text = value
        typed.value = value
    }

    /**
     * Whether the field has been given the caret yet.
     *
     * Once, on arrival. Coming *back* from a result the keyboard stays down: you are returning to
     * a list you were reading, and a keyboard rising over half of it is the opposite of help.
     */
    var arrived = false

    /**
     * The corpus, alive only while the screen is.
     *
     * Five seconds of grace covers a rotation. Opening a result outlasts it, so the rows are read
     * again on the way back — which is also what makes an edit made on that page show up here.
     */
    private val corpus: StateFlow<SearchCorpus?> =
        repo.corpus().map<SearchCorpus, SearchCorpus?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * The results for what was typed, a moment after typing stops.
     *
     * Three things keep typing cheap. The pause: a search starts when the keys go quiet, so a word
     * typed quickly is one search and not six. `transformLatest`: a search still running when the
     * next one is due is cancelled rather than finished and thrown away. And nothing here runs on
     * the main thread — the reading is Room's, the cutting and matching are on Default.
     *
     * Clearing the field is not waited for: an empty field should show what an empty field shows
     * at once. While the index is still being read nothing is emitted at all, so the screen keeps
     * what it had rather than flashing "nothing matches" at a query it has not yet asked.
     */
    val found: StateFlow<SearchFound?> =
        typed
            .debounce { if (it.isBlank()) 0L else PAUSE_MS }
            .map { it.trim() }
            .distinctUntilChanged()
            .combine(corpus) { query, corpus -> query to corpus }
            .transformLatest { (query, corpus) ->
                if (SearchText.terms(query).isEmpty()) {
                    emit(null)
                    return@transformLatest
                }
                if (corpus == null) return@transformLatest
                val results = repo.search(corpus, query)
                // Empty while one workspace is open, so no row names the only place there is.
                // Asked for off the main thread while a workspace may be opening on another; a
                // result without its workspace's name is better than no results.
                val names = runCatching { container.workspaceNames() }.getOrDefault(emptyMap())
                emit(
                    SearchFound(
                        query = query,
                        rows = results.hits.map { SearchRow(it, it.where(names).joinToString(" · ")) },
                        total = results.total,
                    )
                )
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _recent = MutableStateFlow<List<String>>(emptyList())
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    init {
        viewModelScope.launch { _recent.value = withContext(Dispatchers.IO) { recents.load() } }
    }

    /**
     * Reads the archive, each time the screen is shown.
     *
     * Waits for the workspaces to be open first: reached from a widget, the app can be here before
     * seeding has finished, and an archive read then would find no workspaces and say so.
     */
    fun shown() {
        viewModelScope.launch {
            container.seeding.join()
            repo.refreshArchive()
        }
    }

    /** A result was opened, so this search found something and is worth offering again. */
    fun opened() {
        val next = RecentSearches.remember(_recent.value, text)
        if (next == _recent.value) return
        _recent.value = next
        viewModelScope.launch(Dispatchers.IO) { recents.save(next) }
    }

    fun clearRecent() {
        _recent.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) { recents.save(emptyList()) }
    }

    private companion object {
        /** Long enough to span the gap between two keys, short enough to feel like typing. */
        const val PAUSE_MS = 140L
    }
}
