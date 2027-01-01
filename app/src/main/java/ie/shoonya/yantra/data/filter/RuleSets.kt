package ie.shoonya.yantra.data.filter

import ie.shoonya.yantra.data.db.BuiltIns

/**
 * A rule as the builder now draws it: sets of chips. A task shows if it fits **any** set; within a
 * set, **every** chip must match. One set is the plain case, and the only one most people meet.
 *
 * This is not a new format. Sets are [RuleForm]'s own shapes read another way:
 *
 *   one set             `match = ALL`, the set's lines as the rule's lines
 *   several sets        `match = ANY`, each set one [Line.Group] (a group combines the other way)
 *
 * so what is written is what [RuleForm.toFilter] always wrote, and a rule saved here opens in an
 * older build's builder as groups. "Or" across sets plus "none of" inside a chip says nearly every
 * rule people mean ("overdue and not #someday, or high and due this week") without a tree.
 *
 * What does not fit stays whole: a group inside a one-set rule ("due today or started") is one chip
 * that can be read and removed, as a [Line.Raw] always was. Nothing is flattened into something that
 * matches differently — see [withSets] for the one place that could go wrong.
 */
fun RuleForm.toSets(): List<List<Line>> = when {
    lines.isEmpty() -> listOf(emptyList())
    match == Match.ALL -> listOf(lines)
    // At the ANY level a group is an AND of its lines: exactly one set.
    else -> lines.map { if (it is Line.Group) it.lines else listOf(it) }
}

/** [sets] written back into the form. Show, workspaces and their names are the form's own. */
fun RuleForm.withSets(sets: List<List<Line>>): RuleForm {
    val kept = sets.filter { it.isNotEmpty() }
    if (kept.size <= 1) return copy(match = Match.ALL, lines = kept.firstOrNull().orEmpty())
    return copy(
        match = Match.ANY,
        lines = kept.map { set ->
            val only = set.singleOrNull()
            // A lone line is its own set. A lone *group* is not: at this level a group would be read
            // as an AND, and this one is an OR. Wrapped, it is a group of one, which is written as
            // the OR it was — so the rule still matches what it matched.
            if (only != null && only !is Line.Group) only else Line.Group(set)
        },
    )
}

/** Whether a line says anything yet: no labels chosen, an empty group and the like do not. */
fun Line.saysSomething(): Boolean = this is Line.Raw || toFilter(Match.ALL, RuleForm.Saving()) != null

/** The kinds of chip, in the order a set offers them. */
enum class ChipKind(val label: String) {
    WHEN("When"),
    PRIORITY("Priority"),
    LABELS("Labels"),
    LIST("List"),
    ASSIGNED("Assigned"),
    TITLE("Title has…"),
    STARTED("Started"),
    SUBTASKS("Subtasks"),
    TIME("Time spent"),
    ;

    companion object {
        /** Offered on the page as quiet chips; the rest wait behind More. */
        val COMMON = listOf(WHEN, PRIORITY, LABELS, LIST, ASSIGNED)
        val MORE = listOf(TITLE, STARTED, SUBTASKS, TIME)
    }
}

fun Line.kind(): ChipKind? = when (this) {
    is Line.Date -> ChipKind.WHEN
    is Line.Priority -> ChipKind.PRIORITY
    is Line.Labels -> ChipKind.LABELS
    is Line.Lists -> ChipKind.LIST
    is Line.Assignee -> ChipKind.ASSIGNED
    is Line.Title -> ChipKind.TITLE
    is Line.Started -> ChipKind.STARTED
    is Line.Subtasks -> ChipKind.SUBTASKS
    is Line.Time -> ChipKind.TIME
    is Line.Group, is Line.Raw -> null
}

/** A new line of [kind] that says nothing yet, or the sensible first choice where there is no blank. */
fun ChipKind.blank(): Line = when (this) {
    ChipKind.WHEN -> Line.Date(BuiltIns.DUE_DEF_ID, DateOp.IN, span = Span.THIS_WEEK)
    ChipKind.PRIORITY -> Line.Priority(PriorityOp.IS)
    ChipKind.LABELS -> Line.Labels(Pick.ANY)
    ChipKind.LIST -> Line.Lists(Pick.ANY)
    ChipKind.ASSIGNED -> Line.Assignee(Who.ME)
    ChipKind.TITLE -> Line.Title()
    ChipKind.STARTED -> Line.Started(true)
    ChipKind.SUBTASKS -> Line.Subtasks(SubtaskOp.HAS)
    ChipKind.TIME -> Line.Time(TimeOp.SOME)
}

/** The few dates a When chip offers in one tap. Anything else is Custom…, the full editor. */
enum class WhenPreset(val label: String) {
    OVERDUE("Overdue"),
    TODAY_OR_EARLIER("Today or earlier"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    THIS_WEEK("This week"),
    NEXT_7("Next 7 days"),
    NEXT_WEEK("Next week"),
    THIS_MONTH("This month"),
    HAS_DATE("Has a date"),
    NO_DATE("No date"),
    ;

    fun line(defId: String): Line.Date = when (this) {
        OVERDUE -> Line.Date(defId, DateOp.OVERDUE)
        TODAY_OR_EARLIER -> Line.Date(defId, DateOp.ON_OR_BEFORE, DayRef.TODAY)
        TODAY -> Line.Date(defId, DateOp.ON, DayRef.TODAY)
        TOMORROW -> Line.Date(defId, DateOp.ON, DayRef.days(1))
        THIS_WEEK -> Line.Date(defId, DateOp.IN, span = Span.THIS_WEEK)
        NEXT_7 -> Line.Date(defId, DateOp.IN, span = Span.NEXT_7)
        NEXT_WEEK -> Line.Date(defId, DateOp.IN, span = Span.NEXT_WEEK)
        THIS_MONTH -> Line.Date(defId, DateOp.IN, span = Span.THIS_MONTH)
        HAS_DATE -> Line.Date(defId, DateOp.HAS_DATE)
        NO_DATE -> Line.Date(defId, DateOp.NO_DATE)
    }

    companion object {
        /** The preset [line] is, or null when it is a custom date. Fields a preset ignores don't count. */
        fun of(line: Line.Date): WhenPreset? = entries.firstOrNull { p ->
            val want = p.line(line.defId)
            want.op == line.op && when (line.op) {
                DateOp.IN -> want.span == line.span
                DateOp.BETWEEN -> false
                else -> line.op.days == 0 || want.day == line.day
            }
        }
    }
}

/**
 * What a chip says: short, and in the words a person would use. "Due this week", "High, Medium",
 * "Not #someday", "In Yantra, Inbox". The full sentence is [words]; this is the label on a pill.
 */
fun Line.chipWords(names: RuleNames = RuleNames.NONE): String = when (this) {
    is Line.Date -> {
        val field = dateFieldName(defId)
        when (op) {
            DateOp.OVERDUE -> if (defId == BuiltIns.DUE_DEF_ID) "Overdue" else "$field overdue"
            DateOp.HAS_DATE -> "Has a ${field.lowercase()}"
            DateOp.NO_DATE -> "No ${field.lowercase()}"
            DateOp.IN -> "$field ${span.label}"
            DateOp.ON -> "$field ${dayWords(day)}"
            DateOp.ON_OR_BEFORE -> if (day == DayRef.TODAY) "$field today or earlier" else "$field by ${dayWords(day)}"
            DateOp.BETWEEN -> "$field ${dayWords(day)} – ${dayWords(until)}"
            else -> "$field ${op.label} ${dayWords(day)}"
        }
    }
    is Line.Priority -> when (op) {
        PriorityOp.IS, PriorityOp.AT_LEAST -> levels.joinToString(", ").ifEmpty { "Priority" }
        PriorityOp.IS_NOT -> if (levels.isEmpty()) "Priority" else "Not " + levels.joinToString(", ")
        PriorityOp.NONE -> "No priority"
        PriorityOp.ANY -> "Has a priority"
    }
    is Line.Labels -> {
        val tags = ids.map { "#" + (names.label(it) ?: "deleted") }.distinct()
        when {
            tags.isEmpty() -> "Labels"
            pick == Pick.NONE -> "Not " + tags.joinToString(", ")
            pick == Pick.ALL -> tags.joinToString(" and ")
            else -> tags.joinToString(", ")
        }
    }
    is Line.Lists -> {
        val named = ids.map { names.list(it) ?: "a deleted list" }
        when {
            named.isEmpty() -> "List"
            pick == Pick.NONE -> "Not in " + named.joinToString(", ")
            else -> "In " + named.joinToString(", ")
        }
    }
    is Line.Assignee -> when (who) {
        Who.ME -> if (not) "Not assigned to me" else "Assigned to me"
        Who.PERSON -> name.trim().trimStart('@').ifEmpty { "…" }.let { if (not) "Not @$it" else "Assigned to @$it" }
        Who.NOBODY -> "Unassigned"
        Who.ANYBODY -> "Assigned to anyone"
        Who.SOMEONE_ELSE -> "Assigned to someone else"
    }
    is Line.Title -> if (text.isBlank()) "Title has…" else if (not) "Title without “${text.trim()}”" else "Title has “${text.trim()}”"
    is Line.Started -> if (value) "Started" else "Not started"
    is Line.Subtasks -> op.label.replaceFirstChar { it.uppercase() }
    is Line.Time -> when (op) {
        TimeOp.SOME -> "Has focus time"
        TimeOp.NONE -> "No focus time"
        TimeOp.AT_LEAST -> "Focused ${minutesWords(minutes)} or more"
        TimeOp.LESS_THAN -> "Focused under ${minutesWords(minutes)}"
    }
    // Inside a one-set rule a group is an OR; said so.
    is Line.Group -> lines.joinToString(" or ") { it.chipWords(names) }
    is Line.Raw -> words(names).joinToString(" ")
}

/** What a piece of [ruleWords] is, so the screen can colour it the way quick add colours it. */
enum class WordKind { STATUS, DATE, PRIORITY, LABEL, LIST, PERSON, PLAIN, JOIN }

/** One piece of a rule in quick-add words. [labelId] is set for a [WordKind.LABEL]. */
data class RuleWord(val text: String, val kind: WordKind, val labelId: String? = null)

/**
 * The rule in the words quick add already knows — `is:open due:week !high,medium #bug`, sets in
 * brackets joined by OR. Shown under the chips so the syntax is learnt by watching; nothing here has
 * to be typed.
 */
fun ruleWords(show: Show, sets: List<List<Line>>, names: RuleNames = RuleNames.NONE): List<RuleWord> {
    val out = ArrayList<RuleWord>()
    when (show) {
        Show.OPEN -> out += RuleWord("is:open", WordKind.STATUS)
        Show.STARTED -> out += RuleWord("is:started", WordKind.STATUS)
        Show.DONE -> out += RuleWord("is:done", WordKind.STATUS)
        Show.ALL -> Unit
    }
    val said = sets.filter { it.isNotEmpty() }
    said.forEachIndexed { i, set ->
        if (i > 0) out += RuleWord("OR", WordKind.JOIN)
        val words = set.flatMap { it.queryWords(names) }
        if (said.size > 1 && words.size > 1) {
            out += RuleWord("(", WordKind.JOIN)
            out += words
            out += RuleWord(")", WordKind.JOIN)
        } else {
            out += words
        }
    }
    return out
}

private fun slugOf(name: String) = name.filterNot(Char::isWhitespace)

private fun Line.queryWords(names: RuleNames): List<RuleWord> = when (this) {
    is Line.Date -> {
        val f = if (defId == BuiltIns.DEADLINE_DEF_ID) "deadline:" else "due:"
        fun day(d: DayRef) = dayWords(d).removePrefix("the ").replace(' ', '-').lowercase()
        val t = when (op) {
            DateOp.OVERDUE -> if (defId == BuiltIns.DUE_DEF_ID) "overdue" else "${f}overdue"
            DateOp.HAS_DATE -> "${f}any"
            DateOp.NO_DATE -> "${f}none"
            DateOp.IN -> f + when (span) {
                Span.THIS_WEEK -> "week"
                Span.NEXT_WEEK -> "next-week"
                Span.LAST_WEEK -> "last-week"
                Span.THIS_MONTH -> "month"
                Span.NEXT_MONTH -> "next-month"
                Span.NEXT_7 -> "next7"
                Span.NEXT_30 -> "next30"
                Span.LAST_7 -> "last7"
                Span.LAST_30 -> "last30"
            }
            DateOp.ON -> f + day(this.day)
            DateOp.BEFORE -> f + "<" + day(this.day)
            DateOp.ON_OR_BEFORE -> f + "<=" + day(this.day)
            DateOp.AFTER -> f + ">" + day(this.day)
            DateOp.ON_OR_AFTER -> f + ">=" + day(this.day)
            DateOp.BETWEEN -> f + day(this.day) + ".." + day(until)
        }
        listOf(RuleWord(t, WordKind.DATE))
    }
    is Line.Priority -> listOf(
        RuleWord(
            when (op) {
                PriorityOp.IS, PriorityOp.AT_LEAST -> "!" + levels.joinToString(",") { it.lowercase() }
                PriorityOp.IS_NOT -> "-!" + levels.joinToString(",") { it.lowercase() }
                PriorityOp.NONE -> "!none"
                PriorityOp.ANY -> "!any"
            },
            WordKind.PRIORITY,
        ),
    )
    is Line.Labels -> {
        fun tag(id: String) = "#" + slugOf(names.label(id) ?: "deleted")
        when (pick) {
            Pick.ANY -> listOf(RuleWord(ids.joinToString(",") { tag(it) }, WordKind.LABEL, ids.firstOrNull()))
            Pick.ALL -> ids.map { RuleWord(tag(it), WordKind.LABEL, it) }
            Pick.NONE -> ids.map { RuleWord("-" + tag(it), WordKind.LABEL, it) }
        }
    }
    is Line.Lists -> {
        val t = ids.joinToString(",") { "~" + slugOf(names.list(it) ?: "deleted") }
        listOf(RuleWord(if (pick == Pick.NONE) "-$t" else t, WordKind.LIST))
    }
    is Line.Assignee -> listOf(
        RuleWord(
            when (who) {
                Who.ME -> if (not) "-@me" else "@me"
                Who.PERSON -> (if (not) "-@" else "@") + name.trim().trimStart('@')
                Who.NOBODY -> "@none"
                Who.ANYBODY -> "@any"
                Who.SOMEONE_ELSE -> "@others"
            },
            WordKind.PERSON,
        ),
    )
    is Line.Title -> listOf(RuleWord((if (not) "-" else "") + "\"" + text.trim() + "\"", WordKind.PLAIN))
    is Line.Started -> listOf(RuleWord(if (value) "is:started" else "-is:started", WordKind.STATUS))
    is Line.Subtasks -> listOf(
        RuleWord(
            when (op) {
                SubtaskOp.HAS -> "has:subtasks"
                SubtaskOp.HAS_NONE -> "-has:subtasks"
                SubtaskOp.IS_ONE -> "is:subtask"
                SubtaskOp.IS_NOT_ONE -> "-is:subtask"
            },
            WordKind.STATUS,
        ),
    )
    is Line.Time -> listOf(
        RuleWord(
            when (op) {
                TimeOp.SOME -> "focus:>0"
                TimeOp.NONE -> "focus:0"
                TimeOp.AT_LEAST -> "focus:>=${minutesWords(minutes).replace(" ", "")}"
                TimeOp.LESS_THAN -> "focus:<${minutesWords(minutes).replace(" ", "")}"
            },
            WordKind.STATUS,
        ),
    )
    // Inside one set a group is an OR of its lines.
    is Line.Group -> {
        val inner = lines.map { it.queryWords(names) }.filter { it.isNotEmpty() }
        buildList {
            add(RuleWord("(", WordKind.JOIN))
            inner.forEachIndexed { i, w -> if (i > 0) add(RuleWord("OR", WordKind.JOIN)); addAll(w) }
            add(RuleWord(")", WordKind.JOIN))
        }
    }
    is Line.Raw -> listOf(RuleWord("{" + words(names).joinToString(" ") + "}", WordKind.PLAIN))
}

/**
 * The rule in a few words, for the line over a smart list's name — the chips' own words, so what is
 * read there is what is tapped in the builder: "Due this week · High · #bug", or for several sets
 * "Either due today or earlier, or deadline today or earlier". Open is the usual state and goes
 * unsaid; where it looks and where new tasks go are on the rules page, not here.
 */
fun ruleBrief(show: Show, sets: List<List<Line>>, names: RuleNames = RuleNames.NONE): String {
    val said = sets.filter { it.isNotEmpty() }
    fun setWords(set: List<Line>) = set.joinToString(" · ") { it.chipWords(names) }
    val status = when (show) {
        Show.STARTED -> "Started"
        Show.DONE -> "Completed"
        Show.OPEN, Show.ALL -> null
    }
    val body = when (said.size) {
        0 -> null
        1 -> setWords(said.single())
        else -> "Either " + said.joinToString(", or ") { setWords(it).replaceFirstChar(Char::lowercase) }
    }
    return listOfNotNull(status, body).joinToString(" · ")
}
