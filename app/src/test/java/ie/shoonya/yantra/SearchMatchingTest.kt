package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.db.SearchNode
import ie.shoonya.yantra.data.db.SearchTag
import ie.shoonya.yantra.data.search.ArchivedEntry
import ie.shoonya.yantra.data.search.SearchCorpus
import ie.shoonya.yantra.data.search.SearchEngine
import ie.shoonya.yantra.data.search.SearchHit
import ie.shoonya.yantra.data.search.SearchKind
import ie.shoonya.yantra.data.search.SearchState
import ie.shoonya.yantra.data.search.SearchText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * What search finds, and in what order.
 *
 * The rules are the ones a person predicts without being told: capitals do not matter, the start
 * of a word is enough, every word typed has to be somewhere, and the app's own punctuation is never
 * the reason something was missed. Each is pinned here because each is a rule that is easy to break
 * by "improving" the matcher — match anywhere in a word and "art" finds *start*.
 */
class SearchMatchingTest {

    private var clock = 1_000L

    private fun node(
        id: String,
        type: String,
        title: String?,
        parent: String? = null,
        done: Boolean = false,
        ws: String = "",
        at: Long = clock++,
        rank: String = "%06d".format(clock++),
    ) = SearchNode(id, ws, parent, type, title, done, rank, at)

    private fun list(id: String, title: String, ws: String = "") = node(id, NodeType.LIST, title, ws = ws)
    private fun task(id: String, title: String, parent: String, done: Boolean = false, at: Long = clock++) =
        node(id, NodeType.TASK, title, parent, done, at = at)
    private fun note(id: String, text: String, parent: String, at: Long = clock++) =
        node(id, NodeType.PARAGRAPH, text, parent, at = at)

    private fun find(
        query: String,
        nodes: List<SearchNode>,
        tags: List<SearchTag> = emptyList(),
        archived: List<ArchivedEntry> = emptyList(),
        limit: Int = SearchEngine.LIMIT,
    ) = SearchEngine.search(SearchCorpus.build(nodes, tags, archived), query, limit)

    private fun ids(query: String, nodes: List<SearchNode>, tags: List<SearchTag> = emptyList()) =
        find(query, nodes, tags).hits.map { it.id }

    private fun SearchHit.markedTitle() = titleMarks.map { title.substring(it.first, it.last + 1) }
    private fun SearchHit.markedSnippet() =
        snippet!!.marks.map { snippet!!.text.substring(it.first, it.last + 1) }

    // ---- words ----

    @Test
    fun `the start of a word is enough, and the middle of one is not`() {
        val nodes = listOf(list("l", "Work"), task("t", "Team meeting", "l"), task("s", "Restart the router", "l"))
        assertEquals(listOf("t"), ids("mee", nodes))
        assertEquals(emptyList<String>(), ids("eeting", nodes))
        // "art" is inside "Restart" and is not the start of anything.
        assertEquals(emptyList<String>(), ids("art", nodes))
    }

    @Test
    fun `capitals do not matter, in the query or in the text`() {
        val nodes = listOf(list("l", "Work"), task("t", "Call BOB about the Invoice", "l"))
        assertEquals(listOf("t"), ids("bob", nodes))
        assertEquals(listOf("t"), ids("INVOICE", nodes))
    }

    @Test
    fun `accents do not matter either way`() {
        val nodes = listOf(list("l", "Trips"), task("t", "Café in Zürich", "l"), task("u", "Resume draft", "l"))
        assertEquals(listOf("t"), ids("cafe", nodes))
        assertEquals(listOf("t"), ids("zurich", nodes))
        assertEquals(listOf("u"), ids("résumé", nodes))
    }

    @Test
    fun `an accented match is marked on the letters shown, accent included`() {
        val hit = find("cafe", listOf(list("l", "Trips"), task("t", "Le café", "l"))).hits.single()
        assertEquals(listOf("café"), hit.markedTitle())
        // The same word with its accent as a separate combining character: one letter on screen,
        // so the mark has to cover both halves of it.
        val split = find("cafe", listOf(list("l", "Trips"), task("t", "Le cafe\u0301 ouvert", "l"))).hits.single()
        assertEquals(listOf("cafe\u0301"), split.markedTitle())
    }

    @Test
    fun `every word is required, in any order`() {
        val nodes = listOf(
            list("l", "Work"),
            task("both", "Budget meeting with Sam", "l"),
            task("one", "Budget review", "l"),
        )
        assertEquals(listOf("both"), ids("meeting budget", nodes))
        assertEquals(listOf("both"), ids("sam bud mee", nodes))
        assertEquals(emptyList<String>(), ids("budget picnic", nodes))
    }

    @Test
    fun `a query with no words in it finds nothing rather than everything`() {
        val nodes = listOf(list("l", "Work"), task("t", "Anything", "l"))
        assertEquals(0, find("", nodes).total)
        assertEquals(0, find("  # - ", nodes).total)
    }

    @Test
    fun `a word in a script with marks for vowels stays one word`() {
        val nodes = listOf(list("l", "घर"), task("t", "काम पूरा करना", "l"), task("u", "कमरा साफ़", "l"))
        assertEquals(listOf("t"), ids("काम", nodes))
        // Cut at the vowel sign, this would have been the single letter क, and matched both.
        assertEquals(1, SearchText.words("काम").size)
    }

    @Test
    fun `a script written without spaces is matched anywhere in the run`() {
        val nodes = listOf(list("l", "Work"), task("t", "明日の会議の準備", "l"))
        assertEquals(listOf("t"), ids("会議", nodes))
    }

    // ---- the app's own syntax ----

    @Test
    fun `emphasis markers never stand between a query and a word`() {
        val nodes = listOf(
            list("l", "Work"),
            task("t", "Plan", "l"),
            note("n1", "This is **urgent** and `deployable` and un*believ*able", "t"),
        )
        assertEquals(listOf("t"), ids("urgent", nodes))
        assertEquals(listOf("t"), ids("deploy", nodes))
        // Emphasis inside a word: the markers go and the word is whole again.
        val hit = find("unbelievable", nodes).hits.single()
        assertEquals(listOf("unbelievable"), hit.markedSnippet())
        assertFalse(hit.snippet!!.text.contains('*'))
    }

    @Test
    fun `a link is found by what it says and never by its id`() {
        val nodes = listOf(
            list("l", "Work"),
            task("9f1e77aa", "Call Robert", "l"),
            task("t", "Before [[Call Bob|^9f1e77aa]] check the contract", "l"),
        )
        // The target was renamed since the link was written: the page shows the new name, so the
        // new name is what finds it — and what the result shows.
        val hit = find("robert contract", nodes).hits.single()
        assertEquals("t", hit.id)
        assertEquals("Before Call Robert check the contract", hit.title)
        assertEquals(emptyList<String>(), ids("9f1e77aa", nodes))
        assertEquals(emptyList<String>(), ids("9f1", nodes))
    }

    @Test
    fun `a tag finds its task, typed with the hash or without`() {
        val nodes = listOf(list("l", "Home"), task("t", "Buy milk", "l"), task("u", "Buy stamps", "l"))
        val tags = listOf(SearchTag("t", "errands"))
        assertEquals(listOf("t"), ids("#errands", nodes, tags))
        assertEquals(listOf("t"), ids("milk err", nodes, tags))
        val hit = find("errands", nodes, tags).hits.single()
        assertEquals("#errands", hit.snippet!!.text)
        assertEquals(listOf("errands"), hit.markedSnippet())
    }

    @Test
    fun `punctuation in a query is not part of any word`() {
        val nodes = listOf(list("l", "Work"), task("t", "Follow-up with v2-tasks owner", "l"))
        assertEquals(listOf("t"), ids("follow up", nodes))
        assertEquals(listOf("t"), ids("v2-tasks", nodes))
        assertEquals(listOf("t"), ids("~owner @follow", nodes))
    }

    // ---- contents ----

    @Test
    fun `a word that is only in a note finds the task the note is under`() {
        val nodes = listOf(
            list("l", "Work"),
            task("t", "Quarterly planning", "l"),
            note("n0", "Agenda", "t"),
            note("n1", "Remember to book the projector for Thursday", "t"),
        )
        val hit = find("projector", nodes).hits.single()
        assertEquals("t", hit.id)
        assertEquals("Quarterly planning", hit.title)
        assertEquals(emptyList<String>(), hit.markedTitle())
        assertEquals("n1", hit.snippet!!.lineId)
        assertEquals(listOf("projector"), hit.markedSnippet())
    }

    @Test
    fun `words may be split between a title and a note under it`() {
        val nodes = listOf(
            list("l", "Work"),
            task("t", "Meeting with Sam", "l"),
            note("n", "discuss the budget", "t"),
        )
        val hit = find("budget meeting", nodes).hits.single()
        assertEquals(listOf("Meeting"), hit.markedTitle())
        assertEquals(listOf("budget"), hit.markedSnippet())
    }

    @Test
    fun `a heading, a bullet and a numbered line are all contents, and a list has contents too`() {
        val nodes = listOf(
            list("l", "Reading"),
            node("h", NodeType.HEADING, "Fiction shelf", "l"),
            task("t", "Notes", "l"),
            node("b", NodeType.BULLET, "borrowed from Aoife", "t"),
            node("o", NodeType.NUMBERED, "return by Friday", "t"),
        )
        assertEquals(listOf("l"), ids("fiction", nodes))
        assertEquals(listOf("t"), ids("aoife", nodes))
        assertEquals(listOf("t"), ids("friday", nodes))
    }

    @Test
    fun `a subtask is a result of its own, placed under its parent`() {
        val nodes = listOf(
            list("l", "Travel"),
            task("p", "Plan trip", "l"),
            task("c", "Book flights", "p"),
        )
        val hit = find("flights", nodes).hits.single()
        assertEquals("c", hit.id)
        assertNull(hit.snippet)
        assertEquals(listOf("Travel", "Plan trip"), hit.where(emptyMap()))
    }

    @Test
    fun `a long note is cut to the part round the match`() {
        val long = "word ".repeat(60) + "then the needle appears " + "tail ".repeat(60)
        val nodes = listOf(list("l", "Work"), task("t", "Haystack", "l"), note("n", long, "t"))
        val snippet = find("needle", nodes).hits.single().snippet!!
        assertTrue(snippet.text.startsWith("…"))
        assertTrue(snippet.text.endsWith("…"))
        assertTrue("the match should be near the start: ${snippet.text}", snippet.marks.single().first < 30)
        assertEquals("needle", snippet.text.substring(snippet.marks.single().first, snippet.marks.single().last + 1))
    }

    // ---- where it lives ----

    @Test
    fun `the list's name can answer a word, but never the whole query`() {
        val nodes = listOf(
            list("g", "Groceries"),
            task("m", "Buy milk", "g"),
            task("b", "Buy bread", "g"),
        )
        assertEquals(listOf("m"), ids("groceries milk", nodes))
        // Naming the list finds the list — not everything that happens to be in it.
        assertEquals(listOf("g"), ids("groceries", nodes))
    }

    @Test
    fun `a result says where it is, and names the workspace only when there is more than one`() {
        val nodes = listOf(list("l", "Errands", ws = "w1"), node("t", NodeType.TASK, "Post parcel", "l", ws = "w1"))
        val task = find("parcel", nodes).hits.single()
        assertEquals(listOf("Errands"), task.where(emptyMap()))
        assertEquals(listOf("Team", "Errands"), task.where(mapOf("w1" to "Team", "" to "Personal")))
        val asList = find("errands", nodes).hits.single()
        assertEquals(SearchKind.LIST, asList.kind)
        assertEquals(listOf("List", "Team"), asList.where(mapOf("w1" to "Team")))
    }

    @Test
    fun `search crosses workspaces`() {
        val nodes = listOf(
            list("a", "Home", ws = ""),
            node("t1", NodeType.TASK, "Renew passport", "a", ws = ""),
            list("b", "Office", ws = "w2"),
            node("t2", NodeType.TASK, "Passport scan for HR", "b", ws = "w2"),
        )
        assertEquals(setOf("t1", "t2"), ids("passport", nodes).toSet())
    }

    @Test
    fun `things with nothing to open or nothing to say are not results`() {
        val nodes = listOf(
            node("g", NodeType.GROUP, "Projects group"),
            list("l", "Projects"),
            node("i", NodeType.IMAGE, "projects-photo.jpg", "l"),
            // A sitting: an event with no name of its own.
            node("e", NodeType.EVENT, null, "l"),
        )
        assertEquals(listOf("l"), ids("projects", nodes))
    }

    // ---- order ----

    @Test
    fun `a title match comes before a content match`() {
        val nodes = listOf(
            list("l", "Work"),
            task("content", "Weekly notes", "l", at = 9_000),
            note("n", "invoice from the printer", "content", at = 9_000),
            task("title", "Send invoice", "l", at = 100),
        )
        // The content match is far more recent, and still second.
        assertEquals(listOf("title", "content"), ids("invoice", nodes))
    }

    @Test
    fun `open comes before done, and done before archived`() {
        val nodes = listOf(
            list("l", "Work"),
            task("done", "Invoice", "l", done = true, at = 9_000),
            task("open", "Chase the invoice again", "l", at = 100),
        )
        val archived = listOf(ArchivedEntry("", "l", "old", "Invoice", LocalDate.of(2026, 1, 5)))
        val hits = find("invoice", nodes, archived = archived).hits
        // The finished task is the exact title and the newest, and is still below the open one.
        assertEquals(listOf("open", "done", "old"), hits.map { it.id })
        assertEquals(listOf(SearchState.OPEN, SearchState.DONE, SearchState.ARCHIVED), hits.map { it.state })
    }

    @Test
    fun `among equals, the most recently changed comes first`() {
        val nodes = listOf(
            list("l", "Work"),
            task("stale", "Call the bank", "l", at = 100),
            task("fresh", "Call the dentist", "l", at = 5_000),
            task("middle", "Call the school", "l", at = 900),
        )
        assertEquals(listOf("fresh", "middle", "stale"), ids("call", nodes))
    }

    @Test
    fun `a note edited recently lifts the task it is under`() {
        val nodes = listOf(
            list("l", "Work"),
            task("a", "Alpha", "l", at = 100),
            note("na", "the keyword is here", "a", at = 8_000),
            task("b", "Beta", "l", at = 500),
            note("nb", "the keyword is here too", "b", at = 500),
        )
        assertEquals(listOf("a", "b"), ids("keyword", nodes))
    }

    @Test
    fun `the closer the title is to what was typed, the higher it sits`() {
        val nodes = listOf(
            list("l", "Home"),
            task("holds", "Buy oat milk", "l", at = 9_000),
            task("starts", "Milk for the week", "l", at = 5_000),
            task("is", "Milk", "l", at = 100),
        )
        assertEquals(listOf("is", "starts", "holds"), ids("milk", nodes))
    }

    @Test
    fun `a title completed by its list sits below a title that says it all`() {
        val nodes = listOf(
            list("g", "Groceries"),
            task("place", "Milk", "g", at = 9_000),
            list("l", "Home"),
            task("title", "Groceries and milk run", "l", at = 100),
        )
        assertEquals(listOf("title", "place"), ids("groceries milk", nodes))
    }

    @Test
    fun `results are capped, and say how many there were`() {
        val nodes = listOf(list("l", "Work")) + (1..80).map { task("t$it", "Review item $it", "l") }
        val results = find("review", nodes, limit = 50)
        assertEquals(50, results.hits.size)
        assertEquals(80, results.total)
        assertTrue(results.truncated)
    }

    @Test
    fun `a search that is no longer wanted can be stopped part way`() {
        val nodes = listOf(list("l", "Work")) + (1..2_000).map { task("t$it", "Review item $it", "l") }
        val corpus = SearchCorpus.build(nodes)
        var asked = 0
        val stopped = runCatching {
            SearchEngine.search(corpus, "review") { if (++asked == 3) throw IllegalStateException("typed past") }
        }
        assertTrue(stopped.isFailure)
        assertEquals(3, asked)
    }

    // ---- archived ----

    @Test
    fun `an archived task is found by its name, its notes and its tags`() {
        val nodes = listOf(list("l", "Taxes"))
        val archived = listOf(
            ArchivedEntry(
                workspaceId = "", fromPageId = "l", id = "a1", title = "File 2025 return",
                doneAt = LocalDate.of(2026, 4, 1), labels = listOf("finance"),
                lines = listOf("Reference number **TX-4471**"),
            )
        )
        val byName = find("return", nodes, archived = archived).hits.single()
        assertEquals(SearchState.ARCHIVED, byName.state)
        assertEquals(listOf("Taxes"), byName.where(emptyMap()))
        val byNote = find("4471", nodes, archived = archived).hits.single()
        assertEquals("Reference number TX-4471", byNote.snippet!!.text)
        assertNull(byNote.snippet!!.lineId)
        assertNotNull(find("finance", nodes, archived = archived).hits.singleOrNull())
    }
}
