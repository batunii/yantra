package oracle

// The line under a task's title, asked of Android: `rowMetaParts` over random tasks, read in random
// views (`Salience.grammar` and `RowContext.metaContext`).

import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.filter.*
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.ui.format.*
import kotlinx.serialization.Serializable
import oracle.row.ChipData
import oracle.row.Expected
import oracle.row.RowContext
import oracle.row.metaContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@Serializable data class RowTag(val id: String, val name: String, val colour: Long? = null)
@Serializable data class RowPart(
    val text: String, val role: String, val kind: String, val tone: String, val colour: Long? = null, val dot: Long? = null,
)
@Serializable data class RowCase(
    val list: String? = null,
    val listColour: Long? = null,
    val workspaceColour: Long? = null,
    val workspaceId: String,
    val due: String? = null,
    val dueTime: String? = null,
    val deadline: String? = null,
    val assignee: String? = null,
    val tags: List<RowTag>,
    val done: Boolean,
    val doneOn: String? = null,
    /** The view's rule, or null for a list page. */
    val filter: String? = null,
    val singleWorkspace: Boolean,
    val me: String? = null,
    val timing: Boolean,
    val today: String,
    val now: String,
    /** True to read the row as the Week does: under [listedUnder], the hour on the line. */
    val week: Boolean,
    val listedUnder: String? = null,
    val history: Boolean,
    val parts: List<RowPart>,
    val text: String,
)

fun rowCases(count: Int): List<RowCase> {
    java.util.Locale.setDefault(java.util.Locale.US)
    val d = Dice(20261225)
    val today0 = LocalDate.of(2026, 12, 24)
    return (0 until count).map {
        val today = today0.plusDays(d.pick(0, 0, 0, 7, 40).toLong())
        val now = LocalTime.of(d.pick(0, 9, 12, 23), d.pick(0, 30, 59))
        fun day() = today.plusDays(d.pick(0, 0, 0, -1, 1, -2, 2, 30, -300, 400).toLong())
        val ws = d.pick("", "w1", "w1")
        val due = if (d.chance(60)) day() else null
        val tags = List(d.int(4)) { _ -> d.pick(*LABELS) }.distinct().map {
            RowTag("$ws:label:${it.lowercase()}", it, if (d.chance(60)) 0xFF000000L + d.int(100) else null)
        }
        val task = RowMetaTask(
            list = d.pick(null, "Errands", "Errands", " ", "", "Work trips"),
            listColour = if (d.chance(50)) 0xFF112233L else null,
            workspaceColour = if (d.chance(40)) 0xFF445566L else null,
            workspaceId = ws,
            due = due,
            dueTime = if (due != null && d.chance(50)) LocalTime.of(d.pick(0, 9, 12, 18, 23), d.pick(0, 5, 30)) else null,
            deadline = if (d.chance(30)) (if (due != null && d.chance(30)) due else day()) else null,
            assignee = d.pick(null, null, "sai", "Sai", "batunii", " ", "İpek", "ipek"),
            tags = tags.map { MetaTag(it.id, it.name, it.colour) },
            done = d.chance(25),
            doneOn = if (d.chance(30)) day() else null,
        )
        val world = World(d, ZoneId.of("Europe/Dublin"), today, 0).also { w ->
            w.listIds += "l"
            w.taskIds += "t"
        }
        // A rule that names what a row could say: dates, people, tags, lists and repositories.
        fun named(depth: Int): Filter = when (d.int(if (depth < 2) 10 else 6)) {
            0 -> Filter.Prop(d.pick("builtin-due", "builtin-deadline", "builtin-assignee", "builtin-priority"), d.pick(*Op.entries.toTypedArray()), text = "x")
            1 -> Filter.HasLabel(d.pick("", "w1", "w2") + ":label:" + d.pick(*LABELS).lowercase())
            2 -> Filter.InWorkspace(d.pick("", "w1"))
            3 -> Filter.InList(d.pick("l", "l2"))
            4 -> Filter.Done(false)
            5 -> clause(d, world, 2, listOf("", "w1"))
            6, 7 -> Filter.All(List(d.int(3)) { named(depth + 1) })
            8 -> Filter.AnyOf(List(d.int(3)) { named(depth + 1) })
            else -> Filter.Not(named(depth + 1))
        }
        val filter: Filter? = if (d.chance(30)) null else Filter.All(listOf(Filter.Type(NodeType.TASK), named(0), named(1)))
        val single = d.chance(50)
        val me = d.pick(null, "sai", "SAI", "batunii", "ipek", "İpek", "")
        val timing = d.chance(10)
        val week = d.chance(25)
        val history = d.chance(8)
        val listedUnder = if (week) d.pick(today, today, today.plusDays(1), due) else null
        val context = when {
            history -> RowMetaContext(today = today, history = true)
            week -> RowMetaContext(today = today, now = now, listedUnder = listedUnder, showDate = !timing, timeOnLine = true, me = me?.takeIf { it.isNotBlank() })
            else -> {
                val row = RowContext(
                    grammar = Salience.grammar(ViewContext(filter, singleWorkspace = single)),
                    expected = Expected(mapOf(ws to me)),
                )
                row.metaContext(tags.map { ChipData(it.id, isLabel = true) }, ws, timing, today, now)
            }
        }
        val parts = rowMetaParts(task, context)
        RowCase(
            task.list, task.listColour, task.workspaceColour, ws, due?.toString(), task.dueTime?.toString(), task.deadline?.toString(),
            task.assignee, tags, task.done, task.doneOn?.toString(), filter?.let { FilterJson.encodeToString(Filter.serializer(), it) },
            single, me, timing, today.toString(), now.toString(), week, listedUnder?.toString(), history,
            parts.map { RowPart(it.text, it.role.name, it.kind.name, it.tone.name, it.colour, it.dot) },
            rowMetaText(parts),
        )
    }
}
