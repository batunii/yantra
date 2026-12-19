package ie.shoonya.yantra.data.filter

import ie.shoonya.yantra.data.db.BuiltIns
import ie.shoonya.yantra.data.db.NodeType
import ie.shoonya.yantra.data.label.LabelCanon
import ie.shoonya.yantra.data.time.localDateOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * A rule as the builder shows it: a few fixed choices and a list of plain lines.
 *
 * A [Filter] is a tree, and a tree is the right thing to compile and the wrong thing to hand
 * somebody on a phone. So the builder edits this instead — "Due · before · Friday" is one [Line] —
 * and the two functions here are the whole of the translation: [from] reads a stored tree into
 * lines, [toFilter] writes lines back as a tree.
 *
 * It lives beside the filter and not beside the screen because the translation is where a rule
 * can be damaged, and a thing that can damage a rule has to be testable without a screen. The one
 * property everything here is held to: **reading a rule and writing it straight back never changes
 * what it matches**, whoever wrote it and however old it is. Whatever cannot be shown as a line is
 * kept as a [Line.Raw] holding the original clause, never dropped.
 */
data class RuleForm(
    val show: Show = Show.OPEN,
    /** Workspaces the rule is confined to. Empty is everywhere, not nowhere. */
    val workspaces: Set<String> = emptySet(),
    val match: Match = Match.ALL,
    val lines: List<Line> = emptyList(),
    /**
     * The everywhere-name the stored rule gave each workspace it named, by id. Kept so that a
     * workspace this device does not have is written back still findable, not reduced to an id.
     */
    val slugs: Map<String, String> = emptyMap(),
) {
    /** What a rule's answer is frozen against, for the fallbacks older builds read. */
    data class Saving(
        val now: Long = System.currentTimeMillis(),
        val zone: ZoneId = ZoneId.systemDefault(),
        /** Who is signed in, for "assigned to me" on a build that cannot ask. */
        val me: String? = null,
        /** Each open workspace's `owner/name`, by its id here — see [Filter.InWorkspace.slug]. */
        val slugs: Map<String, String> = emptyMap(),
    )

    fun toFilter(saving: Saving = Saving()): Filter {
        val parts = ArrayList<Filter>()
        parts += Filter.Type(NodeType.TASK)
        when (show) {
            Show.OPEN -> parts += Filter.Done(false)
            Show.DONE -> parts += Filter.Done(true)
            // No Done(false) beside it: finishing a task clears in_progress in the same write, so
            // "started" already means "not finished".
            Show.STARTED -> parts += Filter.InProgress(true)
            Show.ALL -> Unit
        }
        val clauses = lines.mapNotNull { it.toFilter(match, saving) }
        // One line is the same rule either way round, and is written the plain way.
        if (match == Match.ANY && clauses.size > 1) parts += Filter.AnyOf(clauses) else parts += clauses
        // No clause at all for "everywhere": the absence is what makes the rule portable, and
        // naming every repo would stop covering one added afterwards.
        when (workspaces.size) {
            0 -> Unit
            1 -> parts += place(workspaces.single(), saving)
            else -> parts += Filter.AnyOf(workspaces.sorted().map { place(it, saving) })
        }
        return Filter.All(parts)
    }

    /** Both names, always: the id for this device and builds that know nothing else, the slug for everyone. */
    private fun place(id: String, saving: Saving) =
        Filter.InWorkspace(id, (saving.slugs[id] ?: slugs[id])?.takeIf { it.isNotBlank() })

    /**
     * The order a new rule's tasks come in when nobody has chosen one: by the first date the rule
     * asks about, since a view about dates is read in date order; otherwise most recent first.
     */
    fun defaultSort(): List<SortSpec> {
        val dated = lines.firstNotNullOfOrNull { (it as? Line.Date)?.takeIf { d -> d.op != DateOp.NO_DATE } }
        return if (dated != null) listOf(SortSpec(by = SortBy.PROP_DATE, defId = dated.defId))
        else listOf(SortSpec(by = SortBy.CREATED, desc = true))
    }

    // ---- editing, by position. A path is one index, or two for a line inside a group. ----

    fun lineAt(path: List<Int>): Line? {
        val top = lines.getOrNull(path.firstOrNull() ?: return null) ?: return null
        return if (path.size == 1) top else (top as? Line.Group)?.lines?.getOrNull(path[1])
    }

    fun replace(path: List<Int>, line: Line): RuleForm = copy(lines = lines.edit(path) { line })

    fun remove(path: List<Int>): RuleForm = copy(
        lines = lines.edit(path) { null }
            // A group nobody is in is not a condition, and one line "any of" is just that line.
            .mapNotNull { if (it is Line.Group && it.lines.isEmpty()) null else it },
    )

    /** Adds at the end of the rule, or of the group at [group]. Returns the form and where it went. */
    fun add(line: Line, group: Int? = null): Pair<RuleForm, List<Int>> {
        val g = group?.let { lines.getOrNull(it) as? Line.Group }
        return if (group != null && g != null) {
            copy(lines = lines.toMutableList().also { it[group] = g.copy(lines = g.lines + line) }) to
                listOf(group, g.lines.size)
        } else {
            copy(lines = lines + line) to listOf(lines.size)
        }
    }

    private fun List<Line>.edit(path: List<Int>, change: (Line) -> Line?): List<Line> {
        val i = path.firstOrNull() ?: return this
        if (i !in indices) return this
        val out = toMutableList()
        if (path.size == 1) {
            val next = change(this[i])
            if (next == null) out.removeAt(i) else out[i] = next
        } else {
            val g = this[i] as? Line.Group ?: return this
            out[i] = g.copy(lines = g.lines.edit(path.drop(1), change))
        }
        return out
    }

    companion object {
        val DEFAULT_PRIORITIES = listOf("High", "Medium", "Low")

        /**
         * Reads a stored rule. [priorities] is the workspace's own order, most pressing first —
         * it is what makes `High or Medium` read back as "at least Medium".
         */
        fun from(filter: Filter, priorities: List<String> = DEFAULT_PRIORITIES): RuleForm {
            val reader = Reader(priorities.ifEmpty { DEFAULT_PRIORITIES })
            val parts = (filter as? Filter.All)?.filters ?: listOf(filter)
            var show = Show.ALL
            var doneSaid = false
            val workspaces = LinkedHashSet<String>()
            val slugs = LinkedHashMap<String, String>()
            fun named(w: Filter.InWorkspace) {
                workspaces += w.workspaceId
                w.slug?.let { slugs[w.workspaceId] = it }
            }
            val rest = ArrayList<Filter>()
            parts.forEach { f ->
                when {
                    // Every smart list is tasks only; the builder never offers to change that.
                    f is Filter.Type && f.value == NodeType.TASK -> Unit
                    f is Filter.Done -> { show = if (f.value) Show.DONE else Show.OPEN; doneSaid = true }
                    f is Filter.InWorkspace -> named(f)
                    f is Filter.AnyOf && f.filters.isNotEmpty() && f.filters.all { it is Filter.InWorkspace } ->
                        f.filters.forEach { named(it as Filter.InWorkspace) }
                    else -> rest += f
                }
            }
            // "Started" with nothing said about done is the Show of that name, which is written
            // exactly so. Beside an explicit open-or-done it is a line, and stays one — reading it
            // as Show would drop the other half on the next save.
            if (!doneSaid) {
                val at = rest.indexOfFirst { it is Filter.InProgress && it.value }
                if (at >= 0) { rest.removeAt(at); show = Show.STARTED }
            }

            // "Any of these" is a rule whose whole remainder is one OR that is not itself a single
            // line — Today is the shipped example: due today or earlier, OR deadline likewise.
            val only = rest.singleOrNull()
            if (only is Filter.AnyOf && only.filters.size > 1 && reader.line(only) == null) {
                return RuleForm(show, workspaces, Match.ANY, only.filters.map { reader.part(it, Match.ANY) }, slugs)
            }
            return RuleForm(show, workspaces, Match.ALL, rest.map { reader.part(it, Match.ALL) }, slugs)
        }
    }
}

enum class Show(val label: String) {
    OPEN("Open"),
    /** node.in_progress — the tasks you have said you are in the middle of. */
    STARTED("Started"),
    ALL("All"),
    DONE("Completed"),
}

/** How a rule's lines combine. A [Line.Group] inside it combines the other way. */
enum class Match(val label: String) {
    ALL("All of these"),
    ANY("Any of these");

    val other: Match get() = if (this == ALL) ANY else ALL
}

enum class DateOp(val label: String) {
    BEFORE("before"),
    ON_OR_BEFORE("on or before"),
    ON("on"),
    ON_OR_AFTER("on or after"),
    AFTER("after"),
    BETWEEN("between"),
    /** A named stretch — this week, the next 7 days. See [Span]. */
    IN("in"),
    /**
     * Its day has gone by. The same clause as "before today", under the name people look for;
     * whether the task is still open is the rule's Show, as it is for every other line.
     */
    OVERDUE("overdue"),
    HAS_DATE("has a date"),
    NO_DATE("has no date");

    /** How many days this needs choosing: none, one, or the two ends of [BETWEEN]. */
    val days: Int get() = when (this) {
        BEFORE, ON_OR_BEFORE, ON, ON_OR_AFTER, AFTER -> 1
        BETWEEN -> 2
        else -> 0
    }
}

/** A stretch of days with a name, both ends included. */
enum class Span(val label: String, val from: DayRef, val to: DayRef) {
    THIS_WEEK("this week", DayRef(DayRel.WEEK_START, 0), DayRef(DayRel.WEEK_END, 0)),
    NEXT_WEEK("next week", DayRef(DayRel.WEEK_START, 1), DayRef(DayRel.WEEK_END, 1)),
    LAST_WEEK("last week", DayRef(DayRel.WEEK_START, -1), DayRef(DayRel.WEEK_END, -1)),
    THIS_MONTH("this month", DayRef(DayRel.MONTH_START, 0), DayRef(DayRel.MONTH_END, 0)),
    NEXT_MONTH("next month", DayRef(DayRel.MONTH_START, 1), DayRef(DayRel.MONTH_END, 1)),
    NEXT_7("the next 7 days", DayRef.TODAY, DayRef.days(7)),
    NEXT_30("the next 30 days", DayRef.TODAY, DayRef.days(30)),
    LAST_7("the last 7 days", DayRef.days(-7), DayRef.TODAY),
    LAST_30("the last 30 days", DayRef.days(-30), DayRef.TODAY),
}

enum class PriorityOp(val label: String) {
    IS("is"),
    /** Anything but these — including a task with no priority at all, which is what "not High" means. */
    IS_NOT("is not"),
    AT_LEAST("at least"),
    NONE("none"),
    ANY("any"),
}

enum class Who(val label: String) {
    ME("me"),
    PERSON(""),
    NOBODY("nobody"),
    ANYBODY("anybody"),
    /** Assigned, and not to me — what has been handed to somebody. */
    SOMEONE_ELSE("someone else"),
}

enum class Pick(val label: String) {
    ANY("any of"),
    ALL("all of"),
    NONE("none of"),
}

enum class SubtaskOp(val label: String) {
    HAS("has subtasks"),
    HAS_NONE("has no subtasks"),
    IS_ONE("is a subtask"),
    IS_NOT_ONE("is not a subtask"),
}

enum class TimeOp(val label: String) {
    SOME("any"),
    NONE("none"),
    AT_LEAST("at least"),
    LESS_THAN("less than"),
}

/** One condition, as one line. */
sealed interface Line {

    data class Date(
        val defId: String,
        val op: DateOp,
        val day: DayRef = DayRef.TODAY,
        /** The far end of [DateOp.BETWEEN]. */
        val until: DayRef = DayRef.TODAY,
        val span: Span = Span.THIS_WEEK,
    ) : Line

    data class Priority(val op: PriorityOp, val levels: List<String> = emptyList()) : Line

    /** [not] only means anything for [Who.ME] and [Who.PERSON]; the others are their own opposites. */
    data class Assignee(val who: Who, val name: String = "", val not: Boolean = false) : Line

    data class Labels(val pick: Pick, val ids: List<String> = emptyList()) : Line

    /**
     * Any of, or none of — never all of: a task is on one list, so "all of these lists" could only
     * ever be empty, and offering it would be offering a rule that cannot match.
     */
    data class Lists(val pick: Pick, val ids: List<String> = emptyList()) : Line

    data class Title(val text: String = "", val not: Boolean = false) : Line

    data class Subtasks(val op: SubtaskOp) : Line

    data class Time(val op: TimeOp, val minutes: Int = 30) : Line

    /** Started or not, as a line — for "started, or due today". Show covers the plain case. */
    data class Started(val value: Boolean = true) : Line

    /** Lines that combine the opposite way to the level they sit in. One deep; deeper is [Raw]. */
    data class Group(val lines: List<Line> = emptyList()) : Line

    /**
     * A clause with no editor here — written by hand, by an older builder, or by a newer build.
     * Shown, removable, and otherwise written back exactly as it was read.
     */
    data class Raw(val filter: Filter) : Line

    /** Null while the line says nothing yet (no labels chosen, an empty group). */
    fun toFilter(level: Match, saving: RuleForm.Saving): Filter? = when (this) {
        is Date -> {
            fun at(op: Op, d: DayRef) = Filter.Prop.onDay(defId, op, d, saving.now, saving.zone)
            fun span(from: DayRef, to: DayRef) = Filter.All(listOf(at(Op.GTE, from), at(Op.LTE, to)))
            when (op) {
                DateOp.BEFORE -> at(Op.LT, day)
                DateOp.ON_OR_BEFORE -> at(Op.LTE, day)
                DateOp.ON_OR_AFTER -> at(Op.GTE, day)
                DateOp.AFTER -> at(Op.GT, day)
                DateOp.ON -> span(day, day)
                DateOp.BETWEEN -> span(day, until)
                DateOp.IN -> span(span.from, span.to)
                DateOp.OVERDUE -> at(Op.LT, DayRef.TODAY)
                DateOp.HAS_DATE -> Filter.Prop(defId, Op.IS_SET)
                DateOp.NO_DATE -> Filter.Prop(defId, Op.NOT_SET)
            }
        }
        is Priority -> {
            val def = BuiltIns.PRIORITY_DEF_ID
            fun anyOf(names: List<String>): Filter? = when (names.size) {
                0 -> null
                1 -> Filter.Prop(def, Op.EQ, text = names.single())
                else -> Filter.AnyOf(names.map { Filter.Prop(def, Op.EQ, text = it) })
            }
            when (op) {
                PriorityOp.IS, PriorityOp.AT_LEAST -> anyOf(levels)
                PriorityOp.IS_NOT -> anyOf(levels)?.let { Filter.Not(it) }
                PriorityOp.NONE -> Filter.Prop(def, Op.NOT_SET)
                PriorityOp.ANY -> Filter.Prop(def, Op.IS_SET)
            }
        }
        is Assignee -> {
            val def = BuiltIns.ASSIGNEE_DEF_ID
            fun maybeNot(f: Filter) = if (not) Filter.Not(f) else f
            when (who) {
                Who.ME -> maybeNot(Filter.Prop.assignedToMe(def, saving.me))
                Who.PERSON -> name.trim().trimStart('@').takeIf { it.isNotEmpty() }
                    ?.let { maybeNot(Filter.Prop(def, Op.EQ, text = it)) }
                Who.NOBODY -> Filter.Prop(def, Op.NOT_SET)
                Who.ANYBODY -> Filter.Prop(def, Op.IS_SET)
                // NEQ, which is "has a value, and it is a different one" — exactly someone else.
                Who.SOMEONE_ELSE -> Filter.Prop.assignedToMe(def, saving.me, Op.NEQ)
            }
        }
        is Labels -> if (ids.isEmpty()) null else {
            val has = ids.map { Filter.HasLabel(it) }
            when (pick) {
                // Wrapped even for one label, as it always was, so the builder in an older build
                // still recognises the line as its own.
                Pick.ANY -> Filter.AnyOf(has)
                Pick.ALL -> Filter.All(has)
                // One label left out is written the way it always has been, bare.
                Pick.NONE -> Filter.Not(if (has.size == 1) has.single() else Filter.AnyOf(has))
            }
        }
        is Lists -> if (ids.isEmpty()) null else {
            val inside = if (ids.size == 1) Filter.InList(ids.single()) else Filter.AnyOf(ids.map { Filter.InList(it) })
            if (pick == Pick.NONE) Filter.Not(inside) else inside
        }
        is Title -> text.trim().takeIf { it.isNotEmpty() }?.let { Filter.Title(it, not) }
        is Subtasks -> when (op) {
            SubtaskOp.HAS -> Filter.HasSubtasks(true)
            SubtaskOp.HAS_NONE -> Filter.HasSubtasks(false)
            SubtaskOp.IS_ONE -> Filter.IsSubtask(true)
            SubtaskOp.IS_NOT_ONE -> Filter.IsSubtask(false)
        }
        is Time -> when (op) {
            TimeOp.SOME -> Filter.TimeSpent(Op.GT, 0)
            TimeOp.NONE -> Filter.TimeSpent(Op.EQ, 0)
            TimeOp.AT_LEAST -> Filter.TimeSpent(Op.GTE, minutes)
            TimeOp.LESS_THAN -> Filter.TimeSpent(Op.LT, minutes)
        }
        is Started -> Filter.InProgress(value)
        is Group -> {
            val inner = lines.mapNotNull { it.toFilter(level.other, saving) }
            when {
                inner.isEmpty() -> null
                inner.size == 1 -> inner.single()
                level == Match.ALL -> Filter.AnyOf(inner)
                else -> Filter.All(inner)
            }
        }
        is Raw -> filter
    }
}

/** What a line needs to be said in words: the names behind the ids it holds. */
interface RuleNames {
    fun label(id: String): String?
    fun list(id: String): String?

    companion object {
        val NONE = object : RuleNames {
            override fun label(id: String): String? = null
            override fun list(id: String): String? = null
        }
    }
}

/**
 * A line as the words it is read as, in order: what it is about, how, and what against.
 *
 * Three slots at most, so the screen can set the first one apart; a slot with nothing to say is
 * left out, never left blank.
 */
fun Line.words(names: RuleNames = RuleNames.NONE): List<String> = when (this) {
    is Line.Date -> listOf(
        dateFieldName(defId),
        op.label,
        when (op) {
            DateOp.BETWEEN -> "${dayWords(day)} and ${dayWords(until)}"
            DateOp.IN -> span.label
            else -> if (op.days == 1) dayWords(day) else ""
        },
    )
    is Line.Priority -> listOf(
        "Priority",
        op.label,
        when (op) {
            PriorityOp.AT_LEAST -> levels.lastOrNull().orEmpty()
            PriorityOp.IS, PriorityOp.IS_NOT -> levels.joinToString(", ").ifEmpty { "…" }
            else -> ""
        },
    )
    is Line.Assignee -> listOf(
        "Assignee",
        if (not) "is not" else "is",
        if (who == Who.PERSON) name.ifBlank { "…" } else who.label,
    )
    is Line.Labels -> listOf(
        "Label",
        pick.label,
        // A label that has since been deleted says so rather than vanishing from a rule that
        // still names it. One name per tag, whichever workspace's row was remembered.
        ids.map { names.label(it) ?: "a deleted label" }.distinct().joinToString(", ").ifEmpty { "…" },
    )
    is Line.Lists -> listOf(
        "List",
        if (pick == Pick.NONE) "is none of" else if (ids.size > 1) "is any of" else "is",
        ids.map { names.list(it) ?: "a deleted list" }.joinToString(", ").ifEmpty { "…" },
    )
    is Line.Title -> listOf("Title", if (not) "doesn't contain" else "contains", text.ifBlank { "…" })
    is Line.Subtasks -> listOf("Subtasks", op.label.removeSuffix(" subtasks"), "")
    is Line.Time -> listOf(
        "Time spent",
        op.label,
        if (op == TimeOp.AT_LEAST || op == TimeOp.LESS_THAN) minutesWords(minutes) else "",
    )
    is Line.Started -> listOf("Status", if (value) "is" else "is not", "started")
    is Line.Group -> lines.map { it.words(names).filter(String::isNotEmpty).joinToString(" ") }
    is Line.Raw -> rawWords(filter)
}.filter { it.isNotEmpty() }

fun dateFieldName(defId: String): String = when (defId) {
    BuiltIns.DUE_DEF_ID -> BuiltIns.DUE_NAME
    BuiltIns.DEADLINE_DEF_ID -> BuiltIns.DEADLINE_NAME
    else -> "Date"
}

/** 90 → "1 h 30 min". */
fun minutesWords(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

private val ABSOLUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** A [DayRef] as somebody would say it: "tomorrow", "Friday", "the end of next week", "20 Dec 2026". */
fun dayWords(day: DayRef): String {
    day.date?.let { iso ->
        return runCatching { LocalDate.parse(iso).format(ABSOLUTE) }.getOrDefault(iso)
    }
    val n = day.n
    fun nth(unit: String) = when (n) {
        0 -> "this $unit"
        1 -> "next $unit"
        -1 -> "last $unit"
        else -> if (n > 0) "the $unit $n ${unit}s on" else "the $unit ${-n} ${unit}s back"
    }
    return when (day.rel) {
        null -> "a day"
        DayRel.DAY -> when {
            n == 0 -> "today"
            n == 1 -> "tomorrow"
            n == -1 -> "yesterday"
            n > 0 -> "in $n days"
            else -> "${-n} days ago"
        }
        DayRel.WEEKDAY ->
            if (n in 1..7) DayOfWeek.of(n).getDisplayName(TextStyle.FULL, Locale.ENGLISH) else "a day"
        DayRel.WEEK_START -> "the start of ${nth("week")}"
        DayRel.WEEK_END -> "the end of ${nth("week")}"
        DayRel.MONTH_START -> "the start of ${nth("month")}"
        DayRel.MONTH_END -> "the end of ${nth("month")}"
    }
}

/** A clause with no editor, said as plainly as it can be. */
private fun rawWords(f: Filter): List<String> = when (f) {
    is Filter.Prop -> listOf(
        when (f.defId) {
            BuiltIns.PRIORITY_DEF_ID -> BuiltIns.PRIORITY_NAME
            BuiltIns.ASSIGNEE_DEF_ID -> BuiltIns.ASSIGNEE_NAME
            BuiltIns.DUE_DEF_ID, BuiltIns.DEADLINE_DEF_ID -> dateFieldName(f.defId)
            else -> "A property"
        },
        when (f.op) {
            Op.EQ -> "is exactly"
            // Not "is not": this one leaves out tasks that have no value at all.
            Op.NEQ -> "is set, and not"
            Op.LT -> "is under"
            Op.LTE -> "is at most"
            Op.GT -> "is over"
            Op.GTE -> "is at least"
            Op.IS_SET -> "is set"
            Op.NOT_SET -> "is not set"
        },
        when {
            f.me -> "me"
            f.day != null -> dayWords(f.day)
            f.dateRel != null -> "today"
            f.text != null -> f.text
            f.number != null -> if (f.number % 1.0 == 0.0) f.number.toLong().toString() else f.number.toString()
            f.date != null -> localDateOf(f.date).format(ABSOLUTE)
            f.bool != null -> if (f.bool) "yes" else "no"
            else -> ""
        },
    )
    is Filter.Unknown -> listOf("A condition", "from a newer Yantra")
    else -> listOf("A condition", "written elsewhere")
}

/** Reads clauses into lines. Holds only what reading depends on: the order priorities come in. */
private class Reader(private val priorities: List<String>) {

    private val dateDefs = setOf(BuiltIns.DUE_DEF_ID, BuiltIns.DEADLINE_DEF_ID)

    /** A clause sitting at a level that combines by [level]: a line, a group of them, or kept raw. */
    fun part(f: Filter, level: Match): Line {
        line(f)?.let { return it }
        // A group combines the other way from its level; one deep, and only when every member is
        // itself a line, because a group shown with a piece missing would be a different rule.
        val members = when {
            level == Match.ALL && f is Filter.AnyOf -> f.filters
            level == Match.ANY && f is Filter.All -> f.filters
            else -> null
        }
        if (members != null && members.size > 1) {
            val lines = members.map { line(it) }
            if (lines.all { it != null }) return Line.Group(lines.filterNotNull())
        }
        return Line.Raw(f)
    }

    /** [f] as a single line, or null when it is not one. */
    fun line(f: Filter): Line? = when (f) {
        is Filter.Prop -> prop(f)
        is Filter.HasLabel -> Line.Labels(Pick.ANY, listOf(f.labelId))
        is Filter.InList -> Line.Lists(Pick.ANY, listOf(f.listId))
        is Filter.InProgress -> Line.Started(f.value)
        is Filter.Title -> Line.Title(f.contains, f.not)
        is Filter.HasSubtasks -> Line.Subtasks(if (f.value) SubtaskOp.HAS else SubtaskOp.HAS_NONE)
        is Filter.IsSubtask -> Line.Subtasks(if (f.value) SubtaskOp.IS_ONE else SubtaskOp.IS_NOT_ONE)
        is Filter.TimeSpent -> when {
            f.op == Op.GT && f.minutes == 0 -> Line.Time(TimeOp.SOME)
            f.op == Op.EQ && f.minutes == 0 -> Line.Time(TimeOp.NONE)
            f.op == Op.GTE -> Line.Time(TimeOp.AT_LEAST, f.minutes)
            f.op == Op.LT -> Line.Time(TimeOp.LESS_THAN, f.minutes)
            else -> null
        }
        is Filter.AnyOf -> when {
            f.filters.isEmpty() -> null
            f.filters.all { it is Filter.HasLabel } ->
                Line.Labels(Pick.ANY, f.filters.map { (it as Filter.HasLabel).labelId })
            f.filters.all { it is Filter.InList } ->
                Line.Lists(Pick.ANY, f.filters.map { (it as Filter.InList).listId })
            else -> priorityLevels(f)?.let { levels ->
                // The top of the scale down to some level is "at least" that level.
                val n = levels.size
                val isPrefix = n > 1 && n <= priorities.size &&
                    levels.map(LabelCanon::key) == priorities.take(n).map(LabelCanon::key)
                Line.Priority(if (isPrefix) PriorityOp.AT_LEAST else PriorityOp.IS, levels)
            }
        }
        is Filter.All -> when {
            f.filters.isEmpty() -> null
            f.filters.all { it is Filter.HasLabel } ->
                Line.Labels(Pick.ALL, f.filters.map { (it as Filter.HasLabel).labelId })
            else -> between(f)
        }
        is Filter.Not -> when (val inner = line(f.filter)) {
            is Line.Labels -> if (inner.pick == Pick.ANY) inner.copy(pick = Pick.NONE) else null
            is Line.Lists -> if (inner.pick == Pick.ANY) inner.copy(pick = Pick.NONE) else null
            is Line.Priority ->
                if (inner.op == PriorityOp.IS || inner.op == PriorityOp.AT_LEAST) inner.copy(op = PriorityOp.IS_NOT) else null
            is Line.Assignee ->
                if ((inner.who == Who.ME || inner.who == Who.PERSON) && !inner.not) inner.copy(not = true) else null
            else -> null
        }
        else -> null
    }

    private fun priorityLevels(f: Filter.AnyOf): List<String>? =
        f.filters.map { p ->
            (p as? Filter.Prop)
                ?.takeIf { it.defId == BuiltIns.PRIORITY_DEF_ID && it.op == Op.EQ && it.text != null }
                ?.text ?: return null
        }

    private fun prop(f: Filter.Prop): Line? = when (f.defId) {
        in dateDefs -> when (f.op) {
            Op.IS_SET -> Line.Date(f.defId, DateOp.HAS_DATE)
            Op.NOT_SET -> Line.Date(f.defId, DateOp.NO_DATE)
            else -> dayOf(f)?.let { day ->
                when (f.op) {
                    Op.LT -> if (day == DayRef.TODAY) Line.Date(f.defId, DateOp.OVERDUE) else Line.Date(f.defId, DateOp.BEFORE, day)
                    Op.LTE -> Line.Date(f.defId, DateOp.ON_OR_BEFORE, day)
                    Op.GTE -> Line.Date(f.defId, DateOp.ON_OR_AFTER, day)
                    Op.GT -> Line.Date(f.defId, DateOp.AFTER, day)
                    else -> null
                }
            }
        }
        BuiltIns.PRIORITY_DEF_ID -> when {
            f.op == Op.EQ && f.text != null -> Line.Priority(PriorityOp.IS, listOf(f.text))
            f.op == Op.IS_SET -> Line.Priority(PriorityOp.ANY)
            f.op == Op.NOT_SET -> Line.Priority(PriorityOp.NONE)
            else -> null
        }
        BuiltIns.ASSIGNEE_DEF_ID -> when {
            f.op == Op.EQ && f.me -> Line.Assignee(Who.ME)
            f.op == Op.NEQ && f.me -> Line.Assignee(Who.SOMEONE_ELSE)
            f.op == Op.EQ && f.text != null -> Line.Assignee(Who.PERSON, f.text)
            f.op == Op.IS_SET -> Line.Assignee(Who.ANYBODY)
            f.op == Op.NOT_SET -> Line.Assignee(Who.NOBODY)
            else -> null
        }
        else -> null
    }

    /**
     * The day a date clause is about. The moving day when it has one; "today" for the older
     * today-relative clauses, which chose their end of the day by name; and for a bare instant
     * (nothing in the app writes one, a hand-edited file might) the calendar day it falls on.
     */
    private fun dayOf(f: Filter.Prop): DayRef? = when {
        f.day != null -> f.day
        f.dateRel != null ->
            // TODAY_START with `<=`, say, is not a whole-day comparison and has no line.
            DayRef.TODAY.takeIf { Filter.Prop.startsDay(f.op) == (f.dateRel == DateRel.TODAY_START) }
        else -> null
    }

    /** `from <= date <= to` as one line: a named stretch, a single day, or the two ends. */
    private fun between(f: Filter.All): Line? {
        if (f.filters.size != 2) return null
        val lo = f.filters[0] as? Filter.Prop ?: return null
        val hi = f.filters[1] as? Filter.Prop ?: return null
        if (lo.defId != hi.defId || lo.defId !in dateDefs || lo.op != Op.GTE || hi.op != Op.LTE) return null
        val from = dayOf(lo) ?: return null
        val to = dayOf(hi) ?: return null
        Span.entries.firstOrNull { it.from == from && it.to == to }?.let {
            return Line.Date(lo.defId, DateOp.IN, span = it)
        }
        return if (from == to) Line.Date(lo.defId, DateOp.ON, from)
        else Line.Date(lo.defId, DateOp.BETWEEN, from, to)
    }
}
