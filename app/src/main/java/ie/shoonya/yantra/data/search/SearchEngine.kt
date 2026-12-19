package ie.shoonya.yantra.data.search

/** The line a content match was found on, cut down to the part round the match. */
data class SearchSnippet(
    val text: String,
    /** The matched parts of [text]. */
    val marks: List<IntRange>,
    /**
     * The node of the line this came from, or null for a tag or an archived line.
     *
     * Nothing uses it yet: a page cannot be opened *at* a line. It is carried so that the day it
     * can, the result already knows which line it meant.
     */
    val lineId: String?,
)

/** One result, ready to draw. */
data class SearchHit(
    val id: String,
    val workspaceId: String,
    val kind: SearchKind,
    val state: SearchState,
    val title: String,
    /** The matched parts of [title]. */
    val titleMarks: List<IntRange>,
    /** Present when the title alone did not account for the query — a content match. */
    val snippet: SearchSnippet?,
    val listTitle: String?,
    val parentTitle: String?,
    val updatedAt: Long,
) {
    /**
     * Where this is, as the parts of one quiet line.
     *
     * [workspaceNames] is empty while only one workspace is open — the rule the app applies to a
     * workspace's colour, applied to its name: a word that is the same on every row says nothing.
     * A smart list never names one, because it is a view across them and lives in none.
     */
    fun where(workspaceNames: Map<String, String>): List<String> {
        val workspace = workspaceNames[workspaceId]?.takeIf { it.isNotBlank() }
        return when (kind) {
            SearchKind.LIST -> listOfNotNull("List", workspace)
            SearchKind.SMART_LIST -> listOf("Smart list")
            SearchKind.TASK, SearchKind.EVENT -> listOfNotNull(workspace, listTitle, parentTitle)
        }
    }
}

data class SearchResults(
    val query: String,
    /** The best of them, in order, at most the limit asked for. */
    val hits: List<SearchHit>,
    /** How many matched in all, so a cut list can say it was cut. */
    val total: Int,
) {
    val truncated: Boolean get() = total > hits.size
}

/**
 * Matching and ranking, over a [SearchCorpus].
 *
 * ## What matches
 *
 * Every word typed has to be found, each at the start of some word, in any order. They do not have
 * to be found in the same place: "budget meeting" finds *Meeting with Sam* whose note says "discuss
 * the budget". A word may also be answered by where a thing lives — its list, the task it is under
 * — so "groceries milk" finds *Buy milk* in Groceries. But at least one word has to be the thing's
 * own, or naming a list would return everything in it.
 *
 * ## What comes first
 *
 * Three keys, in this order:
 *
 * 1. **Open, then done, then archived.** Finished work is findable — "did I already do that" is
 *    one of the things search is for — but it is never what is in the way of what you still have
 *    to do. It is always included rather than put behind a switch: a switch has to be found before
 *    it helps, and a result at the bottom of a list costs nothing to the results above it.
 * 2. **How it matched.** A title that *is* the query, a title that begins with it, a title that
 *    holds it, a title completed by its list's name, and then content: a line that carries the
 *    rest, or words spread over several.
 * 3. **Most recently changed.**
 *
 * The second key is deliberately coarse — six steps, not a score. A fine-grained score would
 * decide nearly every comparison on its own and leave recency as a tie-break that never fires;
 * with six steps most results share one, and what you touched last is what comes up.
 */
object SearchEngine {

    /** How many results are worth showing. More than this is a query that needs another word. */
    const val LIMIT = 50

    private const val WHOLE_TITLE = 0
    private const val TITLE_START = 1
    private const val IN_TITLE = 2
    private const val TITLE_AND_PLACE = 3
    private const val ONE_LINE = 4
    private const val SPREAD = 5

    private class Match(val doc: SearchDoc, val step: Int, val line: Int, val byTag: Boolean)

    /**
     * [checkpoint] is called every few hundred documents and may throw to abandon the search —
     * which is how a query that has been typed past stops costing anything.
     */
    fun search(
        corpus: SearchCorpus,
        query: String,
        limit: Int = LIMIT,
        checkpoint: () -> Unit = {},
    ): SearchResults {
        val terms = SearchText.terms(query)
        if (terms.isEmpty()) return SearchResults(query, emptyList(), 0)
        val all = (1 shl terms.size) - 1

        val matches = ArrayList<Match>()
        corpus.docs.forEachIndexed { i, doc ->
            if (i and 0xFF == 0xFF) checkpoint()
            match(doc, terms, all)?.let { matches += it }
        }
        matches.sortWith(ORDER)
        return SearchResults(query, matches.take(limit).map { hit(it, terms) }, matches.size)
    }

    private val ORDER: Comparator<Match> =
        compareBy<Match> { it.doc.state.ordinal }
            .thenBy { it.step }
            .thenByDescending { it.doc.updatedAt }
            // Past here nothing is being decided; the order only has to be the same every time.
            .thenBy { it.doc.title.text.length }
            .thenBy { it.doc.title.text }
            .thenBy { it.doc.id }

    private fun match(doc: SearchDoc, terms: List<SearchTerm>, all: Int): Match? {
        val inTitle = doc.title.mask(terms)
        if (inTitle == all) {
            val words = doc.title.words
            val step = when {
                words.all { w -> terms.any { w.find(it) >= 0 } } -> WHOLE_TITLE
                terms.any { words.first().find(it) >= 0 } -> TITLE_START
                else -> IN_TITLE
            }
            return Match(doc, step, line = -1, byTag = false)
        }

        val rest = all and inTitle.inv()
        var inLines = 0
        var best = -1
        var bestMask = 0
        doc.lines.forEachIndexed { i, line ->
            val m = line.text.mask(terms)
            if (m == 0) return@forEachIndexed
            inLines = inLines or m
            // The line that answers the most of what the title did not; the first such line wins,
            // because that is the one a person reading the page would have met.
            val better = Integer.bitCount(m and rest) > Integer.bitCount(bestMask and rest) ||
                (best < 0)
            if (better) {
                best = i
                bestMask = m
            }
        }
        var inTags = 0
        for (tag in doc.tags) inTags = inTags or tag.mask(terms)

        val own = inTitle or inLines or inTags
        if (own == 0) return null
        val inPlace = doc.context.mask(terms) and rest
        if (own or inPlace != all) return null

        // Everything the title lacked is answered by where it lives: still a title match.
        if (inTitle != 0 && rest and inPlace.inv() == 0) {
            return Match(doc, TITLE_AND_PLACE, line = -1, byTag = false)
        }
        // A line is shown if one says anything the title did not; failing that it was the tags.
        val useLine = best >= 0 && (bestMask and rest != 0)
        val shownMask = if (useLine) bestMask else inTags
        val step = if (inTitle or shownMask or inPlace == all) ONE_LINE else SPREAD
        return Match(doc, step, line = if (useLine) best else -1, byTag = !useLine)
    }

    private fun hit(m: Match, terms: List<SearchTerm>): SearchHit {
        val doc = m.doc
        val snippet = when {
            m.line >= 0 -> doc.lines[m.line].let { line ->
                around(line.text.text, line.text.marks(terms), line.id)
            }
            m.byTag -> tagSnippet(doc, terms)
            else -> null
        }
        return SearchHit(
            id = doc.id,
            workspaceId = doc.workspaceId,
            kind = doc.kind,
            state = doc.state,
            title = doc.title.text,
            titleMarks = doc.title.marks(terms),
            snippet = snippet,
            listTitle = doc.listTitle,
            parentTitle = doc.parentTitle,
            updatedAt = doc.updatedAt,
        )
    }

    /** A task found by its tags: the tags themselves, written the way they are typed. */
    private fun tagSnippet(doc: SearchDoc, terms: List<SearchTerm>): SearchSnippet? {
        if (doc.tags.isEmpty()) return null
        val text = StringBuilder()
        val marks = ArrayList<IntRange>()
        doc.tags.forEach { tag ->
            if (text.isNotEmpty()) text.append(' ')
            text.append('#')
            val offset = text.length
            text.append(tag.text)
            tag.marks(terms).forEach { marks += (it.first + offset)..(it.last + offset) }
        }
        return SearchSnippet(text.toString(), marks, lineId = null)
    }

    /** How much of a line is kept before its first match, so the match is on screen. */
    private const val LEAD = 24

    /** A row shows one line of this, so anything longer is only memory. */
    private const val SNIPPET_MAX = 160

    /**
     * [text] cut to the part round its first match.
     *
     * A snippet is one line on a phone. A note whose match is two hundred characters in would
     * otherwise show its opening words and an ellipsis, and the reason it was found would be
     * nowhere on screen. The cut lands on a word boundary so it never opens mid-word.
     */
    internal fun around(text: String, marks: List<IntRange>, lineId: String?): SearchSnippet {
        val first = marks.firstOrNull()?.first ?: 0
        var from = 0
        if (first > LEAD) {
            from = first - LEAD
            // Forward to the start of the next word, without going past the match itself.
            val space = text.indexOf(' ', from)
            from = if (space in from until first) space + 1 else first
        }
        var to = minOf(text.length, from + SNIPPET_MAX)
        if (to < text.length && to > from && Character.isHighSurrogate(text[to - 1])) to--
        val head = if (from > 0) "…" else ""
        val tail = if (to < text.length) "…" else ""
        val shift = head.length - from
        val kept = marks.mapNotNull { r ->
            if (r.first < from || r.first >= to) null
            else (r.first + shift)..(minOf(r.last, to - 1) + shift)
        }
        return SearchSnippet(head + text.substring(from, to) + tail, kept, lineId)
    }
}
