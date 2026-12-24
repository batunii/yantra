package oracle

// Search, asked of Android's own `SearchCorpus`, `SearchEngine` and `SearchArchive` over random rows,
// tags, archive files and queries.

import ie.shoonya.yantra.data.db.SearchNode
import ie.shoonya.yantra.data.db.SearchTag
import ie.shoonya.yantra.data.search.*
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import kotlinx.serialization.Serializable
import java.io.File

@Serializable data class SearchRow(
    val id: String, val ws: String, val parent: String? = null, val type: String, val title: String? = null,
    val done: Boolean = false, val rank: String, val updatedAt: Long,
)
@Serializable data class SearchTagRow(val node: String, val name: String)
@Serializable data class SearchSnip(val text: String, val marks: List<List<Int>>, val line: String? = null)
@Serializable data class SearchFound(
    val id: String, val ws: String, val kind: String, val state: String, val title: String, val marks: List<List<Int>>,
    val snippet: SearchSnip? = null, val list: String? = null, val parent: String? = null, val updatedAt: Long,
    val where: List<String>,
)
@Serializable data class SearchAsk(val query: String, val limit: Int, val total: Int, val hits: List<SearchFound>)
@Serializable data class SearchWorld(
    val nodes: List<SearchRow>, val tags: List<SearchTagRow>,
    /** Each workspace's archive, as files. */
    val archives: Map<String, Map<String, String>>,
    /** The workspace names a result may say: empty while only one is open. */
    val names: Map<String, String>,
    val asks: List<SearchAsk>,
)

private val WORDS = arrayOf(
    "buy", "Buy", "milk", "meet", "meeting", "me", "budget", "Budget", "the", "a", "art", "start", "café", "CAFÉ", "cafe",
    "e\u0301cole", "école", "ﬁle", "file", "Ａbc", "abc", "ΟΔΟΣ", "οδός", "οδοσ", "İstanbul", "istanbul", "Straße", "strasse",
    "काम", "करो", "会议记录", "会议", "记录", "ประชุม", "カタカナ", "タカ", "ｶﾀｶﾅ", "한글", "Ångström", "naïve", "co-op", "follow-up",
    "**urgent**", "==lit==", "<u>under</u>", "`code`", "*it*", "#home", "@sai", "~Work", "v2.0", "2027", "x_y", "🎉party", "𝐀𝐁",
    "[[Call Bob|^t1]]", "[[gone|^nope]]", "[[Errands|^l1]]", "½", "Ⅻ", "١٢", "don't", "", "  ",
)
private val TYPES = arrayOf("task", "task", "task", "paragraph", "paragraph", "heading", "bullet", "numbered", "event", "list", "smart_list")

private fun phrase(d: Dice, most: Int) = List(d.int(most + 1)) { d.pick(*WORDS) }.joinToString(d.pick(" ", " ", " ", ", ", "/", "  "))

fun searchWorlds(count: Int): List<SearchWorld> {
    val d = Dice(20270101)
    return (0 until count).map { w ->
        val nodes = ArrayList<SearchRow>()
        val ids = ArrayList<String>()
        val n = 3 + d.int(22)
        for (i in 0 until n) {
            val type = if (i < 2) "list" else d.pick(*TYPES)
            val id = when (i) { 0 -> "l1"; 1 -> "l2"; 2 -> "t1"; else -> "n$i" }
            val parent = if (i < 2) null else if (ids.isEmpty() || d.chance(5)) null else d.of(ids)
            // A title long enough to be cut, with the words late in it, now and then.
            val long = d.chance(12)
            val title = if (d.chance(5)) null else if (long) "lorem ".repeat(d.int(40)) + phrase(d, 4) + " ipsum".repeat(d.int(40)) else phrase(d, 4)
            nodes += SearchRow(id, d.pick("", "", "w1"), parent, type, title, type == "task" && d.chance(30), "%04d".format(d.int(10000)) + i, d.int(6) * 1000L)
            ids += id
        }
        val tags = List(d.int(8)) { SearchTagRow(d.of(ids), d.pick("home", "Home-office", "urgent", "café", "会议", "bug", "v2")) }
        val archives = HashMap<String, Map<String, String>>()
        val archived = ArrayList<ArchivedEntry>()
        for (ws in listOf("", "w1")) {
            if (!d.chance(60)) continue
            val files = LinkedHashMap<String, String>()
            for (page in List(1 + d.int(2)) { d.of(ids) }.distinct()) {
                files["archive/$page.md"] = List(d.int(4)) { i ->
                    val id = if (d.chance(80)) " ^a$w-$ws$i" else ""
                    val done = if (d.chance(70)) " done:2026-0${1 + d.int(9)}-1${d.int(9)}" else ""
                    val tag = if (d.chance(30)) " #" + d.pick("home", "bug", "会议") else ""
                    if (d.chance(10)) "- not a task " + phrase(d, 2) else "- [x] ${phrase(d, 4).replace("\n", " ")}$id$done$tag"
                }.joinToString("\n", postfix = "\n")
                if (d.chance(50)) {
                    val child = "a$w-$ws" + d.int(3)
                    files["archive/pages/$child.md"] = "---\nid: $child\ntype: task\nmodified_at: 2026-12-01T00:00:00Z\n---\n\n" +
                        List(d.int(4)) { d.pick("", "- ", "## ", "1. ", "- [ ] ") + phrase(d, 3) }.joinToString("\n") + "\n"
                }
            }
            archives[ws] = files
        }
        for (ws in listOf("", "w1")) {
            val files = archives[ws] ?: continue
            val root = File.createTempFile("search", "").apply { delete(); mkdirs() }
            files.forEach { (path, text) -> File(root, path).apply { parentFile.mkdirs(); writeText(text) } }
            archived += SearchArchive.read(WorkspaceStore(root, ws))
            root.deleteRecursively()
        }
        val corpus = SearchCorpus.build(
            nodes.map { SearchNode(it.id, it.ws, it.parent, it.type, it.title, it.done, it.rank, it.updatedAt) },
            tags.map { SearchTag(it.node, it.name) },
            archived,
        )
        val names = d.pick(emptyMap(), mapOf("" to "Personal", "w1" to "Team"), mapOf("w1" to " "))
        fun piece(): String {
            // Mostly something that is there: a word off a row, a tag or an archived line, or its start.
            val said = nodes.mapNotNull { it.title } + tags.map { it.name } + archived.map { it.title }
            val from = if (said.isEmpty()) emptyList() else d.of(said).split(' ', ',', '/').filter { it.isNotEmpty() }
            val word = if (from.isNotEmpty() && d.chance(80)) d.of(from) else d.pick(*WORDS)
            return when {
                word.length <= 2 || d.chance(45) -> word
                d.chance(85) -> word.take(1 + d.int(word.length - 1))
                else -> word.substring(1)
            }
        }
        val asks = List(12) {
            val query = List(1 + d.pick(0, 0, 0, 1, 1, 2)) { piece() }.joinToString(" ") + if (d.chance(2)) " a b c d e f g h i j" else ""
            val limit = d.pick(50, 50, 50, 2, 0)
            val found = SearchEngine.search(corpus, query, limit)
            SearchAsk(query, limit, found.total, found.hits.map { h ->
                fun pairs(r: List<IntRange>) = r.map { listOf(it.first, it.last + 1) }
                SearchFound(
                    h.id, h.workspaceId, h.kind.name, h.state.name, h.title, pairs(h.titleMarks),
                    h.snippet?.let { SearchSnip(it.text, pairs(it.marks), it.lineId) }, h.listTitle, h.parentTitle, h.updatedAt,
                    h.where(names),
                )
            })
        }
        SearchWorld(nodes, tags, archives, names, asks)
    }
}
