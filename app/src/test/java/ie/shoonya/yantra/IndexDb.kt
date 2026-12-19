package ie.shoonya.yantra

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.filter.Filter
import ie.shoonya.yantra.data.filter.FilterCompiler
import ie.shoonya.yantra.data.filter.Viewer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The index, on the JVM: a real SQLite holding the tables Room exports, for asking a compiled rule
 * what it actually returns.
 *
 * Built from the schema file Room writes on every build, not from a copy of it kept here, so a
 * column that is renamed breaks these tests the same day it breaks the query.
 */
class IndexDb(val zone: ZoneId) : AutoCloseable {
    private val db: Connection = DriverManager.getConnection("jdbc:sqlite::memory:")
    private var rank = 0

    init {
        val dir = File("schemas/ie.shoonya.yantra.data.db.AppDatabase")
        val latest = dir.listFiles { f -> f.name.endsWith(".json") }!!.maxBy { it.nameWithoutExtension.toInt() }
        val entities = Json.parseToJsonElement(latest.readText())
            .jsonObject["database"]!!.jsonObject["entities"]!!.jsonArray
        db.createStatement().use { st ->
            entities.forEach { e ->
                val table = e.jsonObject["tableName"]!!.jsonPrimitive.content
                st.execute(e.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
        }
    }

    private fun run(sql: String, vararg args: Any?) {
        db.prepareStatement(sql).use { st ->
            args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
            st.executeUpdate()
        }
    }

    fun list(id: String, workspace: String = "") = run(
        "INSERT INTO node (id, workspace_id, parent_id, type, title, rank, done, in_progress, collapsed, indent, pinned, created_at, updated_at) " +
            "VALUES (?, ?, NULL, 'list', ?, ?, 0, 0, 0, 0, 0, 0, 0)",
        id, workspace, id, "r${rank++}",
    )

    fun task(
        id: String,
        parent: String = "inbox",
        title: String = id,
        done: Boolean = false,
        started: Boolean = false,
        workspace: String = "",
    ) = run(
        "INSERT INTO node (id, workspace_id, parent_id, type, title, rank, done, in_progress, collapsed, indent, pinned, created_at, updated_at) " +
            "VALUES (?, ?, ?, 'task', ?, ?, ?, ?, 0, 0, 0, 0, 0)",
        id, workspace, parent, title, "r${rank++}", if (done) 1 else 0, if (started) 1 else 0,
    )

    private fun value(node: String, def: String, text: String? = null, date: Long? = null, timed: Boolean? = null) = run(
        "INSERT INTO property_value (node_id, def_id, workspace_id, v_text, v_date, v_bool, updated_at) VALUES (?, ?, '', ?, ?, ?, 0)",
        node, def, text, date, timed?.let { if (it) 1 else 0 },
    )

    /** An all-day due date, stored as the mapper stores it: the first instant of that day, here. */
    fun dueOn(node: String, day: LocalDate) =
        value(node, BuiltIns.DUE_DEF_ID, date = day.atStartOfDay(zone).toInstant().toEpochMilli(), timed = false)

    /** A timed due date: the instant itself. */
    fun dueAt(node: String, at: LocalDateTime) =
        value(node, BuiltIns.DUE_DEF_ID, date = at.atZone(zone).toInstant().toEpochMilli(), timed = true)

    fun deadline(node: String, day: LocalDate) =
        value(node, BuiltIns.DEADLINE_DEF_ID, date = day.atStartOfDay(zone).toInstant().toEpochMilli())

    fun priority(node: String, text: String) = value(node, BuiltIns.PRIORITY_DEF_ID, text = text)
    fun assignee(node: String, login: String) = value(node, BuiltIns.ASSIGNEE_DEF_ID, text = login)

    fun label(node: String, name: String, workspace: String = "") {
        val id = "$workspace:label:${name.lowercase()}"
        run("INSERT OR IGNORE INTO label (id, workspace_id, name, created_at, updated_at) VALUES (?, ?, ?, 0, 0)", id, workspace, name)
        run("INSERT INTO node_label (node_id, label_id, workspace_id, created_at) VALUES (?, ?, ?, 0)", node, id, workspace)
    }

    fun session(node: String, secs: Int?, outcome: String = "stopped") = run(
        "INSERT INTO focus_session (id, workspace_id, node_id, started_at, planned_secs, actual_secs, outcome, created_at, updated_at) " +
            "VALUES (?, '', ?, 0, 0, ?, ?, 0, 0)",
        "s${rank++}", node, secs, outcome,
    )

    /** The ids a rule returns, asked at [now] by [viewer]. Sorted, because the question is which, not in what order. */
    fun ask(filter: Filter, now: LocalDateTime, viewer: Viewer = Viewer.NONE): List<String> {
        val q = FilterCompiler.compile(
            null, filter, nowMillis = now.atZone(zone).toInstant().toEpochMilli(), viewer = viewer, zone = zone,
        )
        db.prepareStatement(q.sql).use { st ->
            q.args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
            st.executeQuery().use { rs ->
                val out = ArrayList<String>()
                while (rs.next()) out += rs.getString("id")
                return out.sorted()
            }
        }
    }

    override fun close() = db.close()
}
