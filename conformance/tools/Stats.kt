package oracle

// What `StatsViewModel.build` answers over random logs, and the words the page puts on it. The
// Kotlin under test is cut out of the app by oracle.sh (`oracle.stats`); nothing here retypes it.

import ie.shoonya.yantra.data.db.FocusSessionEntity
import ie.shoonya.yantra.data.db.NodeEntity
import ie.shoonya.yantra.ui.format.Durations
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import oracle.stats.*

@Serializable
data class StatsWs(val id: String, val name: String)

@Serializable
data class StatsNode(val id: String, val ws: String, val type: String, val title: String?, val parent: String?, val done: Boolean, val inProgress: Boolean)

@Serializable
data class StatsSession(val id: String, val node: String, val started: Long, val ended: Long?, val planned: Int, val actual: Int?, val outcome: String, val by: String?)

@Serializable
data class StatsRow(
    val key: String, val title: String, val sessions: Int, val secs: Int, val done: Boolean, val inProgress: Boolean,
    val tasks: Int, val place: String?, val ws: String?, val note: String,
)

@Serializable
data class StatsCut(
    val tasks: List<StatsRow>, val lists: List<StatsRow>, val workspaces: List<StatsRow>,
    val tasksInList: Map<String, List<StatsRow>>, val tasksInWorkspace: Map<String, List<StatsRow>>,
    val people: List<StatsRow>, val tasksByPerson: Map<String, List<StatsRow>>,
    val secs: Int, val count: Int, val taskCount: Int,
)

@Serializable
data class StatsCase(
    val today: String, val open: List<StatsWs>, val nodes: List<StatsNode>, val sessions: List<StatsSession>,
    val todaySecs: Int, val todayCount: Int, val weekSecs: Int, val weekCount: Int,
    /** `date completed seconds`, oldest first. */
    val days: List<String>,
    val week: StatsCut, val all: StatsCut, val others: Boolean,
    val activeDays: Int, val strata: List<Int>, val opening: String, val cuts: List<String>,
    val weekWords: List<String>, val allWords: List<String>,
    /** A length, then its headline figure, how TalkBack says it, and how a row says it. */
    val length: Int, val figure: List<String>,
)

private fun row(g: GroupStat, isTask: Boolean) =
    StatsRow(g.key, g.title, g.sessions, g.totalSecs, g.done, g.inProgress, g.tasks, g.where, g.workspaceId, note(g, isTask))

private fun cut(b: Breakdown) = StatsCut(
    b.tasks.map { row(it, true) }, b.lists.map { row(it, false) }, b.workspaces.map { row(it, false) },
    b.tasksInList.mapValues { (_, v) -> v.map { row(it, true) } }, b.tasksInWorkspace.mapValues { (_, v) -> v.map { row(it, true) } },
    b.people.map { row(it, false) }, b.tasksByPerson.mapValues { (_, v) -> v.map { row(it, true) } },
    b.secs, b.count, b.taskCount,
)

fun statsCases(count: Int): List<StatsCase> {
    val zone = ZoneId.of("Asia/Kolkata")
    val titles = listOf("Write the brief", "Call [[Asha]] back", "**Fix** the gate", "", "   ", "Read [the paper](https://example.com/p)", "Sweep", "Ship it")
    return (0 until count).map { n ->
        val d = Dice(9000L + n)
        val today = LocalDate.of(2026, 12, 24).plusDays(d.int(40).toLong() - 20)
        val open = listOf(StatsWs("", "Personal")) + listOf(StatsWs("work", "Work"), StatsWs("home", "Home")).take(d.pick(0, 1, 2, 2))
        val nodes = mutableListOf<StatsNode>()
        open.forEach { ws ->
            val groups = d.int(3)
            repeat(1 + d.int(4)) { i ->
                nodes += StatsNode("${ws.id}l$i", ws.id, d.pick("list", "list", "list", "smart_list", "group"), d.of(titles), null, false, false)
            }
            val lists = nodes.filter { it.ws == ws.id }
            repeat(2 + d.int(6 + groups)) { i ->
                val above = nodes.filter { it.ws == ws.id && it.id.startsWith("${ws.id}t") }
                val parent = when {
                    d.chance(15) -> null
                    above.isNotEmpty() && d.chance(30) -> d.of(above).id
                    else -> d.of(lists).id
                }
                nodes += StatsNode("${ws.id}t$i", ws.id, "task", d.of(titles), parent, d.chance(30), d.chance(20))
            }
        }
        val tasks = nodes.filter { it.type == "task" }
        // A week most of the time, sometimes nothing recent: the page opens on All time then.
        val old = d.chance(12)
        val noon = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val shared = d.chance(55)
        val sessions = (0 until d.pick(0, 1, 2, 4, 8, 14, 25, 45)).map { i ->
            val daysAgo = if (old) 7 + d.int(30) else d.pick(0, 0, 1, 2, 3, 4, 5, 6, 7, 8, 20, -1)
            // Up to a quarter of a day either side of noon, or right by midnight, so a zone matters.
            val at = noon - daysAgo * 86_400_000L + (if (d.chance(20)) d.pick(-1, 1) * 43_200_000L + d.int(600) - 300 else d.int(43_000_000) - 21_500_000L) + i
            val actual = if (d.chance(12)) null else d.pick(0, 30, 59, 60, 300, 900, 1500, 1500, 3600, 5400, 7200)
            val outcome = d.pick("ran_out", "ran_out", "stopped", "interrupted", "lost", "discarded")
            val by = if (shared && d.chance(50)) d.pick("sai", "SAI-work", "Asha", "asha", "noor", "Sai") else null
            StatsSession("s$i", d.of(tasks).id, at, if (actual == null) null else at + 1000L * actual, d.pick(0, 1500, 3000), actual, outcome, by)
        }
        val entities = nodes.associate {
            it.id to NodeEntity(id = it.id, workspaceId = it.ws, parentId = it.parent, type = it.type, title = it.title, rank = "a",
                done = it.done, inProgress = it.inProgress, createdAt = 0, updatedAt = 0)
        }
        val wsOf = nodes.associate { it.id to it.ws }
        // `focus.all()`: newest first.
        val log = sessions.sortedByDescending { it.started }.map {
            FocusSessionEntity(id = it.id, workspaceId = wsOf.getValue(it.node), nodeId = it.node, startedAt = it.started, endedAt = it.ended,
                plannedSecs = it.planned, actualSecs = it.actual, outcome = it.outcome, by = it.by, createdAt = 0, updatedAt = 0)
        }
        val container = Container(Nodes(entities), open.map { Workspace(it.id, it.name) }, today, zone)
        val s = Model(container).build(log)
        val review = weekReview(s)
        val length = d.pick(-5, 0, 1, 42, 59, 60, 61, 119, 3599, 3600, 3660, 7200, 86_400, 359_999, 360_000, 363_600, 500_000, d.int(400_000))
        StatsCase(
            today.toString(), open, nodes, sessions.shuffled(java.util.Random(n.toLong())),
            s.todaySecs, s.todayCount, s.weekSecs, s.weekCount,
            s.days.map { "${it.date} ${it.completed} ${it.totalSecs}" },
            cut(s.week), cut(s.allTime), s.others,
            review.activeDays, review.strataDayCounts, opening(s).label, cutsOffered(s).map { it.label },
            heroWords(Span.WEEK, s, review), heroWords(Span.ALL_TIME, s, review),
            length, figure(length) + Durations.ofSeconds(length),
        )
    }
}
