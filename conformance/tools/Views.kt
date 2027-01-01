package oracle

// What a saved smart list shows: random workspaces, written as files by Android's own page codec,
// indexed by its own reconciler, and asked random rules compiled by its own FilterCompiler. The SQL
// is run by tools/run-views.py against the tables Room exports, so the answer is Android's twice over.

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.filter.*
import ie.shoonya.yantra.data.format.*
import ie.shoonya.yantra.data.workspace.WorkspaceReconciler
import ie.shoonya.yantra.data.workspace.WorkspaceStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Random

@Serializable data class ViewStore(val id: String, val slug: String? = null, val files: Map<String, String>)
@Serializable data class ViewAsk(
    val filterJson: String,
    val sortJson: String,
    val scopeRootId: String? = null,
    /** The phone's task order when it was asked (`TaskOrder`). */
    val order: String,
    val sql: String,
    val args: List<JsonPrimitive>,
    val doneSql: String? = null,
    val doneArgs: List<JsonPrimitive>? = null,
)
@Serializable data class ViewRows(
    val node: List<Map<String, JsonElement>>,
    val property_value: List<Map<String, JsonElement>>,
    val label: List<Map<String, JsonElement>>,
    val node_label: List<Map<String, JsonElement>>,
    val focus_session: List<Map<String, JsonElement>>,
)
@Serializable data class ViewWorld(
    val zone: String,
    val now: Long,
    val logins: Map<String, String>,
    val fallback: String? = null,
    val stores: List<ViewStore>,
    val rows: ViewRows,
    val views: List<ViewAsk>,
)

internal class Dice(seed: Long) {
    private val r = Random(seed)
    fun int(bound: Int) = r.nextInt(bound)
    fun chance(percent: Int) = r.nextInt(100) < percent
    fun <T> pick(vararg of: T): T = of[r.nextInt(of.size)]
    fun <T> of(list: List<T>): T = list[r.nextInt(list.size)]
}

private val TITLES = arrayOf(
    "Send the invoice", "INVOICE Acme", "invoice", "Café booking", "CAFÉ", "café", "50% off", "50 percent",
    "x_y", "xay", "back\\slash", "Dublin trip", "éclair", "Éclair", "Σίγμα", "a b", "ab", "Straße", "İstanbul",
    "one", "Two", "three", "zeta", "Alpha", "alpha", "_under", "[[abc|Call Bob]]", "**bold** words", "",
)
private val WORDS = arrayOf(
    "invoice", "INV", "Café", "CAFÉ", "café", "%", "50%", "_", "x_y", "\\", "a b", "é", "É", "σίγμα", "Σ", "ss", "i",
    "", " ", "  invoice  ", "zzz", "[[", "e", "a",
)
internal val LABELS = arrayOf("bug", "Bug", "BUG", "work-trips", "Épée", "épée", "ÉPÉE", "someday", "x", "Σας")
private val PRIORITIES = arrayOf("High", "high", "HIGH", "Medium", "Low", "Higher", "Ünï", "ünï")
internal val PEOPLE = arrayOf("sai", "Sai", "SAI", "batunii", "Batunii", "other", "Émile", "émile")

internal class World(val d: Dice, val zone: ZoneId, val today: LocalDate, val index: Int) {
    var seq = 0
    fun id(prefix: String) = "$prefix$index-${seq++}"
    val listIds = ArrayList<String>()
    val taskIds = ArrayList<String>()
    val pageTaskIds = ArrayList<String>()

    fun day(): LocalDate = today.plusDays((d.int(25) - 12).toLong() * (if (d.chance(10)) 7 else 1))
    fun stamp(): Instant = Instant.ofEpochMilli(1_790_000_000_000L + d.int(40) * 86_400_000L + d.int(3))

    fun task(): TaskRef {
        val id = id("t")
        taskIds += id
        val status = d.pick(TaskStatus.OPEN, TaskStatus.OPEN, TaskStatus.OPEN, TaskStatus.IN_PROGRESS, TaskStatus.DONE)
        val due = if (!d.chance(55)) null else {
            val value = if (d.chance(65)) DueValue.AllDay(day()) else DueValue.At(
                day().atTime(d.pick(0, 1, 9, 12, 23), d.pick(0, 0, 30, 59)).atZone(zone).toInstant()
            )
            val reminders = if (d.chance(30)) DueSpec.reminders(List(1 + d.int(3)) { d.pick(0, 5, 30, 60, 1440, -10) }) else emptyList()
            DueSpec(value, reminders)
        }
        return TaskRef(
            id = id,
            title = d.pick(*TITLES),
            status = status,
            due = due,
            deadline = if (d.chance(25)) day() else null,
            priority = if (d.chance(40)) d.pick(*PRIORITIES) else null,
            labels = if (d.chance(30)) List(1 + d.int(2)) { d.pick(*LABELS) }.distinct() else emptyList(),
            assignee = if (d.chance(35)) d.pick(*PEOPLE) else null,
            doneAt = if (status == TaskStatus.DONE && d.chance(80)) day() else null,
        )
    }

    fun block(): Block = when (d.int(16)) {
        0 -> Prose(d.pick(*TITLES))
        1 -> Heading(d.pick(*TITLES))
        2 -> Bullet(d.pick(*TITLES), d.int(2))
        3 -> Numbered(d.pick(*TITLES))
        4 -> InkRef(id("ink"))
        5 -> ImageRef(id("image"))
        6 -> day().let { day ->
            val start = day.atTime(9, 0)
            EventRef(id = id("e"), title = d.pick(*TITLES), time = EventTime(start, start.plusHours(1)),
                labels = if (d.chance(50)) listOf(d.pick(*LABELS)) else emptyList())
        }
        else -> task()
    }

    /** The pages of one workspace, by id. A task with a page of its own is nested two deep at most. */
    fun pages(local: Boolean): List<PageDoc> {
        val out = ArrayList<PageDoc>()
        fun nest(blocks: List<Block>, parent: String, depth: Int) {
            blocks.filterIsInstance<TaskRef>().forEach { t ->
                if (depth < 3 && d.chance(if (depth == 0) 25 else 15)) {
                    val inner = List(d.int(4)) { block() }
                    pageTaskIds += t.id
                    out += PageDoc(id = t.id, type = NodeType.TASK, parent = parent, title = null, modifiedAt = stamp(), device = "d", blocks = inner)
                    nest(inner, t.id, depth + 1)
                }
            }
        }
        repeat(2 + d.int(2)) { n ->
            val id = id("l")
            listIds += id
            val blocks = List(3 + d.int(9)) { block() }
            out += PageDoc(
                id = id, type = NodeType.LIST, parent = null, title = d.pick(*TITLES), modifiedAt = stamp(), device = "d",
                systemKey = if (local && n == 0) "inbox" else null, blocks = blocks,
            )
            nest(blocks, id, 0)
        }
        return out
    }

    /** Session ids are unique across the workspaces, as real ones are. */
    fun focusLog(ws: String): String {
        val lines = ArrayList<String>()
        repeat(d.int(25)) {
            val session = "s$ws-${d.int(12)}"
            val node = if (taskIds.isEmpty() || d.chance(5)) "gone" else d.of(taskIds)
            val ended = d.chance(75)
            val secs = d.pick(0, 1, 59, 60, 600, 1799, 1800, 1801, 3600, 5400, 7200)
            val outcome = d.pick("ran_out", "stopped", "interrupted", "lost", "discarded", "discarded")
            lines += listOf(
                session, node, "1798000000000", if (ended) "${1798000000000 + d.int(100000)}" else "", "0",
                if (ended) "$secs" else "", if (outcome == "ran_out") "1" else "0", if (ended) outcome else "",
            ).joinToString("\t").trimEnd()
            if (d.chance(5)) lines += "torn"
        }
        return lines.joinToString("") { it + "\n" }
    }
}

private fun dayRef(d: Dice, today: LocalDate): DayRef = when (d.int(6)) {
    0 -> DayRef(DayRel.DAY, d.int(15) - 7)
    1 -> DayRef(DayRel.WEEKDAY, d.int(10) - 1)
    2 -> DayRef(d.pick(DayRel.WEEK_START, DayRel.WEEK_END), d.int(5) - 2)
    3 -> DayRef(d.pick(DayRel.MONTH_START, DayRel.MONTH_END), d.int(5) - 2)
    4 -> DayRef(date = d.pick(today.toString(), today.plusDays(3).toString(), today.minusDays(2).toString(), "soon", "2027-02-30"))
    else -> DayRef(n = d.int(3))
}

private fun propClause(d: Dice, w: World): Filter.Prop {
    val defId = d.pick("builtin-due", "builtin-due", "builtin-deadline", "builtin-priority", "builtin-assignee", "d")
    val op = d.pick(*Op.entries.toTypedArray())
    val midnight = { w.day().atStartOfDay(w.zone).toInstant().toEpochMilli() }
    var p = Filter.Prop(defId, op)
    fun value(kind: Int) {
        p = when (kind) {
            0 -> p.copy(text = d.pick(*(PRIORITIES + PEOPLE + arrayOf("", "A"))))
            1 -> p.copy(number = d.pick(0.0, 5.0, 30.0, 60.0, -10.0, 1440.0, 0.5))
            2 -> p.copy(date = midnight() + d.pick(0L, -1L, 1L, 43_200_000L))
            3 -> p.copy(bool = d.chance(50))
            4 -> p.copy(dateRel = d.pick(DateRel.TODAY_START, DateRel.TODAY_END))
            5 -> p.copy(day = dayRef(d, w.today))
            else -> p
        }
    }
    // Mostly the value the column holds, sometimes another, sometimes two, sometimes none.
    val natural = when (defId) {
        "builtin-priority", "builtin-assignee" -> 0
        else -> d.pick(2, 4, 5, 5)
    }
    if (d.chance(70)) value(natural) else value(d.int(7))
    if (d.chance(12)) value(d.int(7))
    if (d.chance(15) || (defId == "builtin-assignee" && d.chance(40))) p = p.copy(me = true)
    return p
}

internal fun clause(d: Dice, w: World, depth: Int, ws: List<String>): Filter {
    val kind = d.int(if (depth < 3) 19 else 15)
    return when (kind) {
        0 -> Filter.Done(d.chance(30))
        1 -> Filter.InProgress(d.chance(60))
        2 -> Filter.Type(d.pick(NodeType.TASK, NodeType.TASK, NodeType.LIST, NodeType.BULLET, NodeType.INK, NodeType.EVENT, "Task"))
        3, 4, 5 -> propClause(d, w)
        6 -> Filter.HasLabel(d.pick(*ws.toTypedArray(), "gone") + ":label:" + d.pick(*LABELS).lowercase())
            .let { if (d.chance(8)) Filter.HasLabel(d.pick(*LABELS)) else it }
        7 -> Filter.InWorkspace(d.pick(*ws.toTypedArray(), "elsewhere"), d.pick(null, "owner/repo", "OWNER/Repo", "me/notes", ""))
        8 -> Filter.InList(if (d.chance(10)) "gone" else d.of(w.listIds + w.listIds + w.pageTaskIds + w.taskIds))
        9 -> Filter.Title(d.pick(*WORDS), d.chance(35))
        10 -> Filter.HasSubtasks(d.chance(60))
        11 -> Filter.IsSubtask(d.chance(60))
        12 -> Filter.TimeSpent(d.pick(*Op.entries.toTypedArray()), d.pick(0, 1, 10, 30, 90, -1))
        13 -> Filter.Unknown(JsonObject(mapOf("kind" to JsonPrimitive("moon_phase"))))
        14 -> propClause(d, w)
        15, 16 -> Filter.All(List(d.int(4)) { clause(d, w, depth + 1, ws) })
        17 -> Filter.AnyOf(List(d.int(4)) { clause(d, w, depth + 1, ws) })
        else -> Filter.Not(clause(d, w, depth + 1, ws))
    }
}

private fun sorts(d: Dice): List<SortSpec> = if (d.chance(25)) emptyList() else List(1 + d.int(if (d.chance(20)) 3 else 1)) {
    val by = d.pick(*SortBy.entries.toTypedArray())
    val defId = when (by) {
        SortBy.PROP_DATE -> d.pick("builtin-due", "builtin-due", "builtin-deadline", "builtin-priority")
        SortBy.PROP_TEXT -> d.pick("builtin-priority", "builtin-assignee", "builtin-due")
        SortBy.PROP_NUMBER -> d.pick("builtin-due", "builtin-priority")
        else -> null
    }
    SortSpec(by, defId, d.chance(40), d.chance(80))
}

private fun json(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(if (v) 1 else 0)
    is Number -> JsonPrimitive(v)
    else -> error("$v")
}

private fun row(vararg of: Pair<String, Any?>) = of.associate { it.first to json(it.second) }

/** [worlds] workspaces sets, [perWorld] rules asked of each. */
private fun viewWorlds(worlds: Int, perWorld: Int, scratch: File): List<ViewWorld> {
    val d = Dice(20261224)
    return (0 until worlds).map { n ->
        val zone = ZoneId.of(d.pick("Europe/Dublin", "Europe/Dublin", "Asia/Kolkata", "America/Santiago", "Pacific/Auckland"))
        val at: LocalDateTime = d.pick(
            LocalDateTime.of(2026, 12, 24, 10, 0), LocalDateTime.of(2026, 12, 31, 23, 30), LocalDateTime.of(2027, 3, 28, 12, 0),
            LocalDateTime.of(2027, 1, 4, 0, 0), LocalDateTime.of(2026, 9, 6, 8, 0), LocalDateTime.of(2027, 2, 28, 17, 45),
        )
        val w = World(d, zone, at.toLocalDate(), n)
        val ids = if (d.chance(50)) listOf("", "w1") else listOf("")
        val stores = ids.map { ws ->
            val files = LinkedHashMap<String, String>()
            files[".yantra/manifest.json"] = """{"name":"W","createdAt":${1_700_000_000_000L + d.int(1000)}}"""
            w.pages(ws == "").forEach { files["pages/${it.id}.md"] = PageCodec.encode(it) }
            if (d.chance(70)) {
                files[".yantra/meta/labels.json"] = FilterJson.encodeToString(
                    ListSerializer(ie.shoonya.yantra.data.workspace.LabelDef.serializer()),
                    List(d.int(4)) { d.pick(*LABELS) }.distinctBy { it.lowercase() }
                        .map { ie.shoonya.yantra.data.workspace.LabelDef("$ws:label:${it.lowercase()}", it) },
                )
            }
            val log = w.focusLog(ws)
            if (log.isNotEmpty()) files[d.pick("focus", "focus", "pomodoro") + "/2026-12.log"] = log
            ViewStore(ws, if (ws == "w1") d.pick("owner/repo", "Owner/Repo", null) else d.pick(null, null, "me/notes"), files)
        }

        val logins = LinkedHashMap<String, String>()
        ids.forEach { if (d.chance(20)) logins[it] = d.pick("sai", "Batunii", "") }
        val fallback = d.pick("Sai", "sai", "batunii", "Émile", null, "")
        val viewer = Viewer(logins, fallback)
        val places = stores.map { Place(it.id, it.slug) }
        val now = at.atZone(zone).toInstant().toEpochMilli()

        val node = ArrayList<Map<String, JsonElement>>()
        val values = ArrayList<Map<String, JsonElement>>()
        val labels = ArrayList<Map<String, JsonElement>>()
        val links = ArrayList<Map<String, JsonElement>>()
        val focus = ArrayList<Map<String, JsonElement>>()
        stores.forEach { s ->
            val root = File(scratch, "w$n-${s.id.ifEmpty { "local" }}")
            s.files.forEach { (path, text) -> File(root, path).also { it.parentFile.mkdirs() }.writeText(text) }
            val ix = WorkspaceReconciler.read(WorkspaceStore(root, s.id), now = 0L, zone = zone)
            // Indexer.inParentOrder: a parent that is not here is no parent.
            val here = ix.nodes.mapTo(HashSet()) { it.id }
            ix.nodes.forEach {
                node += row(
                    "id" to it.id, "workspace_id" to it.workspaceId, "parent_id" to it.parentId?.takeIf { p -> p in here },
                    "type" to it.type, "title" to it.title, "rank" to it.rank, "done" to it.done, "in_progress" to it.inProgress,
                    "system_key" to it.systemKey, "created_at" to it.createdAt, "updated_at" to it.updatedAt,
                )
            }
            ix.values.forEach {
                values += row(
                    "node_id" to it.nodeId, "def_id" to it.defId, "workspace_id" to it.workspaceId, "v_text" to it.vText,
                    "v_number" to it.vNumber, "v_bool" to it.vBool, "v_date" to it.vDate,
                )
            }
            ix.labels.forEach { labels += row("id" to it.id, "workspace_id" to it.workspaceId, "name" to it.name) }
            ix.nodeLabels.forEach { links += row("node_id" to it.nodeId, "label_id" to it.labelId, "workspace_id" to it.workspaceId) }
            ix.focus.forEach {
                focus += row("id" to it.id, "workspace_id" to it.workspaceId, "node_id" to it.nodeId, "actual_secs" to it.actualSecs, "outcome" to it.outcome)
            }
            root.deleteRecursively()
        }

        val wsIds = ids.toList()
        val views = List(perWorld) { asked ->
            val some = List(1 + d.int(3)) { clause(d, w, 0, wsIds) }
            val filter: Filter = when (d.int(10)) {
                0, 1, 2, 3 -> Filter.All(listOf(Filter.Type(NodeType.TASK)) + some)
                4, 5 -> Filter.All(listOf(Filter.Type(NodeType.TASK), Filter.Done(false)) + some)
                6 -> Filter.All(listOf(Filter.Type(NodeType.TASK), Filter.Done(false)))
                else -> some.first()
            }
            val filterJson = FilterJson.encodeToString(Filter.serializer(), filter)
            val sort = sorts(d)
            val sortJson = FilterJson.encodeToString(ListSerializer(SortSpec.serializer()), sort)
            // By turns, so the dice fall as they did before there was an order.
            val order = TaskOrder.entries[asked % TaskOrder.entries.size]
            val scope = if (d.chance(8)) d.of(w.listIds + w.pageTaskIds) else null
            // As SmartListRepository.query and queryCompleted read and compile it.
            val read = parseFilter(filterJson).inPlaces(places)
            val open = FilterCompiler.compile(scope, read, sort, now, workspaceId = null, viewer = viewer, zone = zone, order = order)
            val done = completedVariant(read)?.let { FilterCompiler.compile(scope, it, emptyList(), now, workspaceId = null, viewer = viewer, zone = zone, order = order) }
            fun args(list: List<Any>) = list.map { json(it) as JsonPrimitive }
            ViewAsk(filterJson, sortJson, scope, order.name, open.sql, args(open.args), done?.sql, done?.let { args(it.args) })
        }
        ViewWorld(zone.id, now, logins, fallback, stores, ViewRows(node, values, labels, links, focus), views)
    }
}

fun writeViews(out: String, worlds: Int, perWorld: Int) {
    val scratch = java.nio.file.Files.createTempDirectory("yantra-views").toFile()
    try {
        File(out).writeText(kotlinx.serialization.json.Json.encodeToString(ListSerializer(ViewWorld.serializer()), viewWorlds(worlds, perWorld, scratch)))
    } finally {
        scratch.deleteRecursively()
    }
}
