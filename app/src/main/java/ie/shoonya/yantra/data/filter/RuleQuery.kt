package ie.shoonya.yantra.data.filter

import ie.shoonya.yantra.data.db.BuiltIns
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Reading typed rule words back into sets — the other half of [ruleWords], for "Type instead".
 *
 * The language is the one the readout under the chips already shows, so a person learns it by
 * watching and never has to. It is the quick-add words plus three joiners:
 *
 *   `#bug` `~Yantra` `@me` `!high,medium`      the capture words, as in quick add
 *   `due:week` `deadline:<=fri` `overdue`      dates
 *   `is:open` `is:started` `has:subtasks`      the rest, named
 *   space = and · comma = any of · `-` = not · `OR` between sets · `( )` around a set or an or-chip
 *
 * Whatever reads here writes back the same through [ruleWords] — the property the tests hold. A
 * clause with no words of its own (written by hand, by a newer build) shows as `{…}` and is
 * carried through by the text it shows ([QueryContext.raws]); it cannot be typed from nothing.
 */
data class QueryContext(
    /** A tag as typed, without `#`, to the id it names — or null for no such label. */
    val label: (String) -> String?,
    /** A list as typed, without `~` (spaces removed), to its id — or null. */
    val list: (String) -> String?,
    /** A priority as typed to the workspace's own spelling of it — or null for no such level. */
    val priority: (String) -> String? = { it.replaceFirstChar(Char::uppercase) },
    /** `{…}` texts already in the rule, to the clause each stands for. */
    val raws: Map<String, Line> = emptyMap(),
)

sealed interface QueryResult {
    data class Read(val show: Show, val sets: List<List<Line>>) : QueryResult
    /** Where it went wrong, in words to show under the field. Nothing is changed. */
    data class Wrong(val why: String) : QueryResult
}

/** The words as one line of text, brackets against what they hold: `is:open (overdue -#someday) OR (…)`. */
fun ruleText(words: List<RuleWord>): String = buildString {
    words.forEachIndexed { i, w ->
        if (i > 0 && words[i - 1].text != "(" && w.text != ")") append(' ')
        append(w.text)
    }
}

fun readRule(text: String, context: QueryContext): QueryResult = try {
    Parser(tokens(text), context).rule()
} catch (e: Wrong) {
    QueryResult.Wrong(e.message ?: "That can't be read as a rule.")
}

private class Wrong(why: String) : Exception(why)

/** Words, with brackets split off, a "quoted title" kept whole and a `{…}` kept whole. */
private fun tokens(text: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    val cur = StringBuilder()
    fun flush() { if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() } }
    while (i < text.length) {
        val c = text[i]
        when {
            c.isWhitespace() -> flush()
            c == '(' || c == ')' -> { flush(); out += c.toString() }
            c == '"' -> {
                val end = text.indexOf('"', i + 1)
                if (end < 0) throw Wrong("A quote is opened and never closed.")
                cur.append(text, i, end + 1); i = end
            }
            c == '{' -> {
                val end = text.indexOf('}', i + 1)
                if (end < 0) throw Wrong("A { is opened and never closed.")
                cur.append(text, i, end + 1); i = end
            }
            else -> cur.append(c)
        }
        i++
    }
    flush()
    return out
}

private class Parser(private val t: List<String>, private val cx: QueryContext) {
    private var at = 0
    private var show: Show? = null

    /** A set's piece while reading: a chip, or a bracket not yet known to be a whole set or an or-chip. */
    private sealed interface Item
    private data class Chip(val line: Line) : Item
    private data class Bracket(val lines: List<Line>, val ors: List<Line>?) : Item

    fun rule(): QueryResult.Read {
        val sets = ArrayList<List<Item>>()
        var set = ArrayList<Item>()
        while (at < t.size) {
            val w = t[at++]
            when {
                w.equals("OR", ignoreCase = true) -> {
                    if (set.isEmpty()) throw Wrong("OR needs something on each side.")
                    sets += set; set = ArrayList()
                }
                w == "(" -> set += group()
                w == ")" -> throw Wrong("A ) has no ( to close.")
                // The status said before anything else is the whole rule's.
                show == null && sets.isEmpty() && set.isEmpty() && statusOf(w) != null -> show = statusOf(w)
                else -> set += Chip(term(w))
            }
        }
        if (set.isEmpty() && sets.isNotEmpty()) throw Wrong("OR needs something on each side.")
        sets += set
        val read = sets.map { items ->
            val only = items.singleOrNull()
            // A set written as one bracket — `(overdue -#someday) OR …` — is that set.
            if (only is Bracket && only.ors == null) only.lines
            else items.map { item ->
                when (item) {
                    is Chip -> item.line
                    is Bracket -> Line.Group(item.ors ?: throw Wrong("Brackets inside a set are for \"this OR that\"."))
                }
            }
        }
        return QueryResult.Read(show ?: Show.ALL, read.map(::joinLabels))
    }

    /**
     * `#bug #ui` is one chip, "#bug and #ui", and `-#a -#b` is one, "Not #a, #b" — the way the
     * chips write them — so typed words come back as the chips they were, not one chip per tag.
     */
    private fun joinLabels(set: List<Line>): List<Line> {
        fun merge(lines: List<Line>, pick: Pick, picks: (Line.Labels) -> Boolean): List<Line> {
            val alike = lines.filter { it is Line.Labels && picks(it) }
            if (alike.size < 2) return lines
            val first = lines.indexOf(alike.first())
            val joined = Line.Labels(pick, alike.flatMap { (it as Line.Labels).ids }.distinct())
            return lines.filterIndexed { i, l -> i == first || l !in alike }.map { if (it === alike.first()) joined else it }
        }
        val all = merge(set, Pick.ALL) { (it.pick == Pick.ANY && it.ids.size == 1) || it.pick == Pick.ALL }
        return merge(all, Pick.NONE) { it.pick == Pick.NONE }
    }

    /** After a `(`: either a set's chips (no OR), or single chips joined by OR. */
    private fun group(): Bracket {
        val arms = ArrayList<MutableList<Line>>()
        var arm = ArrayList<Line>()
        while (true) {
            if (at >= t.size) throw Wrong("A ( is never closed.")
            val w = t[at++]
            when {
                w == ")" -> break
                w == "(" -> throw Wrong("Brackets go one deep.")
                w.equals("OR", ignoreCase = true) -> { if (arm.isEmpty()) throw Wrong("OR needs something on each side."); arms += arm; arm = ArrayList() }
                else -> arm += term(w)
            }
        }
        if (arm.isEmpty()) throw Wrong(if (arms.isEmpty()) "Empty brackets." else "OR needs something on each side.")
        arms += arm
        return if (arms.size == 1) Bracket(arms.single(), null)
        else Bracket(emptyList(), arms.map { it.singleOrNull() ?: throw Wrong("Inside brackets, each side of OR is one condition.") })
    }

    private fun statusOf(w: String): Show? = when (w.lowercase()) {
        "is:open" -> Show.OPEN
        "is:started" -> Show.STARTED
        "is:done" -> Show.DONE
        "is:all", "is:any" -> Show.ALL
        else -> null
    }

    private fun term(raw: String): Line {
        if (raw.startsWith("{") && raw.endsWith("}")) {
            return cx.raws[raw] ?: throw Wrong("$raw was made elsewhere and can't be typed. Leave it as it was, or delete it.")
        }
        val not = raw.startsWith("-") && raw.length > 1
        val w = if (not) raw.substring(1) else raw
        val lower = w.lowercase()
        fun noNot(what: String): Nothing = throw Wrong("\"-\" can't go before $what.")
        return when {
            w.startsWith("\"") -> Line.Title(w.trim('"'), not)
            w.startsWith("#") -> {
                val ids = w.removePrefix("#").split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.map { tag ->
                    cx.label(tag) ?: throw Wrong("There is no label called #$tag.")
                }
                if (ids.isEmpty()) throw Wrong("# needs a label name after it.")
                Line.Labels(if (not) Pick.NONE else Pick.ANY, ids)
            }
            w.startsWith("~") -> {
                val ids = w.removePrefix("~").split(',').map { it.trim().removePrefix("~") }.filter { it.isNotEmpty() }.map { name ->
                    cx.list(name) ?: throw Wrong("There is no list called ~$name.")
                }
                if (ids.isEmpty()) throw Wrong("~ needs a list name after it.")
                Line.Lists(if (not) Pick.NONE else Pick.ANY, ids)
            }
            w.startsWith("!") -> {
                val v = lower.removePrefix("!")
                when (v) {
                    "none" -> if (not) noNot("!none") else Line.Priority(PriorityOp.NONE)
                    "any" -> if (not) noNot("!any") else Line.Priority(PriorityOp.ANY)
                    else -> {
                        val levels = w.removePrefix("!").split(',').map { it.trim() }.filter { it.isNotEmpty() }
                            .map { cx.priority(it) ?: throw Wrong("There is no priority called !$it.") }
                        if (levels.isEmpty()) throw Wrong("! needs a priority after it, like !high.")
                        Line.Priority(if (not) PriorityOp.IS_NOT else PriorityOp.IS, levels)
                    }
                }
            }
            w.startsWith("@") -> when (lower) {
                "@me" -> Line.Assignee(Who.ME, not = not)
                "@none", "@nobody" -> if (not) Line.Assignee(Who.ANYBODY) else Line.Assignee(Who.NOBODY)
                "@any", "@anybody" -> if (not) Line.Assignee(Who.NOBODY) else Line.Assignee(Who.ANYBODY)
                "@others" -> if (not) noNot("@others") else Line.Assignee(Who.SOMEONE_ELSE)
                "@" -> throw Wrong("@ needs a name after it.")
                else -> Line.Assignee(Who.PERSON, w.removePrefix("@"), not)
            }
            lower == "overdue" -> if (not) noNot("overdue") else Line.Date(BuiltIns.DUE_DEF_ID, DateOp.OVERDUE)
            lower.startsWith("due:") -> date(BuiltIns.DUE_DEF_ID, lower.removePrefix("due:"), not)
            lower.startsWith("deadline:") -> date(BuiltIns.DEADLINE_DEF_ID, lower.removePrefix("deadline:"), not)
            lower == "is:started" -> Line.Started(!not)
            lower == "has:subtasks" -> Line.Subtasks(if (not) SubtaskOp.HAS_NONE else SubtaskOp.HAS)
            lower == "is:subtask" -> Line.Subtasks(if (not) SubtaskOp.IS_NOT_ONE else SubtaskOp.IS_ONE)
            lower.startsWith("focus:") -> if (not) noNot("focus:") else focus(lower.removePrefix("focus:"))
            statusOf(w) != null -> throw Wrong("$w goes at the very start, before anything else.")
            else -> throw Wrong("“$raw” isn't a word rules know. Try #label, ~list, @person, !priority or due:week.")
        }
    }

    private fun date(def: String, v: String, not: Boolean): Line {
        if (not) throw Wrong("\"-\" can't go before a date. Use a different date instead, like due:none.")
        if (v.isEmpty()) throw Wrong("${dateFieldName(def).lowercase()}: needs a day after it, like due:today.")
        fun span(s: Span) = Line.Date(def, DateOp.IN, span = s)
        when (v) {
            "overdue" -> return Line.Date(def, DateOp.OVERDUE)
            "any" -> return Line.Date(def, DateOp.HAS_DATE)
            "none" -> return Line.Date(def, DateOp.NO_DATE)
            "week", "this-week" -> return span(Span.THIS_WEEK)
            "next-week" -> return span(Span.NEXT_WEEK)
            "last-week" -> return span(Span.LAST_WEEK)
            "month", "this-month" -> return span(Span.THIS_MONTH)
            "next-month" -> return span(Span.NEXT_MONTH)
            "next7" -> return span(Span.NEXT_7)
            "next30" -> return span(Span.NEXT_30)
            "last7" -> return span(Span.LAST_7)
            "last30" -> return span(Span.LAST_30)
        }
        if (".." in v) {
            val (a, b) = v.split("..", limit = 2)
            return Line.Date(def, DateOp.BETWEEN, day(a), day(b))
        }
        val (op, rest) = when {
            v.startsWith("<=") -> DateOp.ON_OR_BEFORE to v.drop(2)
            v.startsWith(">=") -> DateOp.ON_OR_AFTER to v.drop(2)
            v.startsWith("<") -> DateOp.BEFORE to v.drop(1)
            v.startsWith(">") -> DateOp.AFTER to v.drop(1)
            else -> DateOp.ON to v
        }
        return Line.Date(def, op, day(rest))
    }

    /** The day words [dayWords] writes, hyphenated, and a few short forms people type. */
    private fun day(v: String): DayRef {
        val s = v.trim().lowercase()
        when (s) {
            "today" -> return DayRef.TODAY
            "tomorrow" -> return DayRef.days(1)
            "yesterday" -> return DayRef.days(-1)
            "start-of-this-week" -> return DayRef(DayRel.WEEK_START)
            "end-of-this-week" -> return DayRef(DayRel.WEEK_END)
            "start-of-next-week" -> return DayRef(DayRel.WEEK_START, 1)
            "end-of-next-week" -> return DayRef(DayRel.WEEK_END, 1)
            "start-of-last-week" -> return DayRef(DayRel.WEEK_START, -1)
            "end-of-last-week" -> return DayRef(DayRel.WEEK_END, -1)
            "start-of-this-month" -> return DayRef(DayRel.MONTH_START)
            "end-of-this-month" -> return DayRef(DayRel.MONTH_END)
            "start-of-next-month" -> return DayRef(DayRel.MONTH_START, 1)
            "end-of-next-month" -> return DayRef(DayRel.MONTH_END, 1)
        }
        Regex("in-(\\d+)-days?").matchEntire(s)?.let { return DayRef.days(it.groupValues[1].toInt()) }
        Regex("(\\d+)-days?-ago").matchEntire(s)?.let { return DayRef.days(-it.groupValues[1].toInt()) }
        DayOfWeek.entries.firstOrNull { d ->
            val full = d.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH).lowercase()
            s == full || s == full.take(3)
        }?.let { return DayRef.weekday(it) }
        runCatching { LocalDate.parse(s) }.getOrNull()?.let { return DayRef.on(it) }
        runCatching {
            LocalDate.parse(s.split('-').joinToString("-") { it.replaceFirstChar(Char::uppercase) }, DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH))
        }.getOrNull()?.let { return DayRef.on(it) }
        throw Wrong("“$v” isn't a day rules know. Try today, friday, in-3-days or 2027-01-15.")
    }

    private fun focus(v: String): Line {
        fun minutes(s: String): Int {
            val m = Regex("(?:(\\d+)h)?(?:(\\d+)m)?").matchEntire(s)
            if (m == null || s.isEmpty()) throw Wrong("“$s” isn't a length. Try 30m, 1h or 1h30m.")
            return (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
        }
        return when {
            v == ">0" -> Line.Time(TimeOp.SOME)
            v == "0" -> Line.Time(TimeOp.NONE)
            v.startsWith(">=") -> Line.Time(TimeOp.AT_LEAST, minutes(v.drop(2)))
            v.startsWith("<") -> Line.Time(TimeOp.LESS_THAN, minutes(v.drop(1)))
            else -> throw Wrong("focus: takes >0, 0, >=30m or <1h.")
        }
    }
}
